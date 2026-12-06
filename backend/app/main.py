"""BoloSahayak backend.

    uvicorn app.main:app --host 0.0.0.0 --port 8080

Point the app at http://<host>:8080/v1/ (docs/API_SETUP.md). Everything runs in memory until BS_STORE=firestore.
"""

from __future__ import annotations

import asyncio
import html
import json
import logging
import re
import sys
from pathlib import Path
from urllib.parse import quote, urlencode

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import FileResponse, HTMLResponse, JSONResponse

from .agent.cache import METRICS
from .agent.engine import SessionRegistry
from .config import Settings, get_settings
from .deps import Services, build_services
from .routes import api, live, voice

STATIC = Path(__file__).parent / "static"


class JsonLogs(logging.Formatter):
    """One JSON line per log, with Cloud Logging's `severity`. Never log request bodies: they hold personal data."""

    def format(self, record: logging.LogRecord) -> str:
        out = {"severity": record.levelname, "message": record.getMessage(), "logger": record.name}
        if record.exc_info:
            out["exception"] = self.formatException(record.exc_info)
        return json.dumps(out, ensure_ascii=False)


def _setup_logging(settings: Settings) -> None:
    handler = logging.StreamHandler(sys.stdout)
    handler.setFormatter(JsonLogs() if settings.env == "prod" else logging.Formatter("%(levelname)s %(name)s: %(message)s"))
    logging.basicConfig(level=logging.INFO, handlers=[handler], force=True)


def create_app(settings: Settings | None = None, services: Services | None = None) -> FastAPI:
    settings = settings or get_settings()
    _setup_logging(settings)
    app = FastAPI(title="BoloSahayak API", version=settings.version,
                  docs_url=None if settings.env == "prod" else "/docs", redoc_url=None, openapi_url=None if settings.env == "prod" else "/openapi.json")
    app.state.services = services or build_services(settings)
    app.state.sessions = SessionRegistry(settings.session_ttl_s)
    app.state.extractor = None
    app.state.tts = None
    if settings.gemini_api_key and settings.tts_voice and settings.gemini_tts_model:
        from .voice_tts import Tts

        app.state.tts = Tts(settings.gemini_api_key, settings.gemini_tts_model, cache_dir=settings.tts_cache_dir)
        if settings.tts_cache_dir:
            from .agent.engine import fixed_phrases

            app.state.tts.allow_disk(fixed_phrases())

            @app.on_event("startup")
            async def prewarm_voice():
                # In the background: the server answers at once; fixed phrases are ready a minute later.
                phrases = fixed_phrases()[: max(0, settings.tts_prewarm_max)]
                app.state.prewarm = asyncio.create_task(app.state.tts.prewarm(phrases))
    if settings.gemini_api_key:
        from .agent.extract import GeminiExtractor

        app.state.extractor = GeminiExtractor(settings.gemini_api_key, settings.gemini_text_model, settings.llm_timeout_s)

    app.include_router(api.router)
    app.include_router(voice.router)
    app.include_router(live.router)
    app.state.live_connect = None  # tests swap in a fake Gemini Live session

    @app.exception_handler(RequestValidationError)
    async def bad_request(_: Request, exc: RequestValidationError):
        # Don't echo the submitted values back (they can contain personal data).
        fields = sorted({".".join(str(p) for p in e.get("loc", [])[1:]) for e in exc.errors()})
        return JSONResponse({"detail": "Invalid request", "fields": fields}, status_code=422)

    @app.middleware("http")
    async def security_headers(request: Request, call_next):
        response = await call_next(request)
        response.headers.setdefault("X-Content-Type-Options", "nosniff")
        response.headers.setdefault("Referrer-Policy", "no-referrer")
        if request.url.path.startswith("/v1/"):
            response.headers.setdefault("Cache-Control", "no-store")
        return response

    @app.get("/healthz", include_in_schema=False)
    async def healthz():
        return {"ok": True, "version": settings.version}

    @app.get("/", include_in_schema=False)
    async def root():
        body = {"service": "BoloSahayak API", "version": settings.version}
        if settings.env == "dev":
            body |= await app.state.services.store.stats()
            body["ai_cost"] = METRICS.snapshot()
        return body

    @app.get("/v1/stats", include_in_schema=False)
    async def ai_stats():
        """How turns were served (rules, cache, small model, voice model). Counts only, no content. Dev only."""
        if settings.env != "dev":
            return JSONResponse({"detail": "Not found"}, status_code=404)
        return METRICS.snapshot()

    @app.get("/connect", include_in_schema=False)
    async def connect_page(request: Request):
        """Phone-friendly page that links the BoloSahayak app to this server (run_server.py shows it as a QR code)."""
        if not settings.connect_page:
            return JSONResponse({"detail": "Not found"}, status_code=404)
        host = request.headers.get("x-forwarded-host") or request.headers.get("host", "")
        scheme = request.headers.get("x-forwarded-proto") or request.url.scheme
        if not re.fullmatch(r"[A-Za-z0-9.-]+(:\d+)?", host) or scheme not in ("http", "https"):
            return JSONResponse({"detail": "Bad host"}, status_code=400)
        base = f"{scheme}://{host}"
        pin = app.state.services.pq.fingerprint()
        query = urlencode({"url": base, "pin": pin})
        fallback = settings.app_download_url or base + "/connect"
        intent = f"intent://server?{query}#Intent;scheme=bolosahayak;package=com.bolosahayak.app;S.browser_fallback_url={quote(fallback, safe='')};end"
        page = (STATIC / "connect.html").read_text(encoding="utf-8")
        for k, v in {"{{BASE}}": base, "{{INTENT}}": intent, "{{DEEPLINK}}": f"bolosahayak://server?{query}",
                     "{{DOWNLOAD}}": settings.app_download_url, "{{PIN}}": pin,
                     "{{LIVE}}": "on" if settings.gemini_api_key else "off"}.items():
            page = page.replace(k, html.escape(v, quote=True))
        return HTMLResponse(page, headers={"Cache-Control": "no-store"})

    @app.get("/delete-account", include_in_schema=False)
    async def delete_account_page():
        """The web link Google Play asks for in the Data safety form."""
        return FileResponse(STATIC / "delete-account.html")

    return app


app = create_app()
