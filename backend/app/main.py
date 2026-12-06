"""BoloSahayak backend.

    uvicorn app.main:app --host 0.0.0.0 --port 8080

Point the app at http://<host>:8080/v1/ (docs/API_SETUP.md). Everything runs in memory until BS_STORE=firestore.
"""

from __future__ import annotations

import json
import logging
import sys
from pathlib import Path

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import FileResponse, JSONResponse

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
        return body

    @app.get("/delete-account", include_in_schema=False)
    async def delete_account_page():
        """The web link Google Play asks for in the Data safety form."""
        return FileResponse(STATIC / "delete-account.html")

    return app


app = create_app()
