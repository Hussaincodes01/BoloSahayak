"""Shared services and request identity (install id, optional account, App Check, rate limits)."""

from __future__ import annotations

import asyncio
import logging
import re
import time
from collections import defaultdict
from dataclasses import dataclass

from fastapi import Depends, HTTPException, Request, WebSocket

from .config import Settings, get_settings
from .pq import PQKeys
from .crypto import FieldCrypto, sha256
from .store.base import Store

log = logging.getLogger("bs.deps")

INSTALL_ID_RE = re.compile(r"^[A-Za-z0-9-]{8,64}$")


class RateLimiter:
    """Fixed-window counter per key. Per instance; Cloud Run keeps a few warm instances, which is fine for abuse control."""

    def __init__(self) -> None:
        self._hits: dict[str, list[float]] = defaultdict(list)

    def allow(self, key: str, limit: int, window_s: float) -> bool:
        now = time.monotonic()
        hits = [t for t in self._hits[key] if now - t < window_s]
        allowed = len(hits) < limit
        if allowed:
            hits.append(now)
        self._hits[key] = hits
        if len(self._hits) > 50_000:  # keep memory bounded
            self._hits.clear()
        return allowed


@dataclass
class Services:
    settings: Settings
    store: Store
    crypto: FieldCrypto
    limiter: RateLimiter
    pq: PQKeys


def build_services(settings: Settings | None = None, store: Store | None = None) -> Services:
    settings = settings or get_settings()
    if store is None:
        if settings.store == "firestore":
            from .store.firestore import FirestoreStore

            store = FirestoreStore(settings.gcp_project, settings.firestore_database)
        elif settings.store == "sqlite":
            from .store.sqlite import SqliteStore

            store = SqliteStore(settings.sqlite_path)
        else:
            from .store.memory import MemoryStore

            store = MemoryStore()
    return Services(settings, store, FieldCrypto(settings.field_key), RateLimiter(), PQKeys(settings.pq_kem_seed, settings.pq_sig_seed))


def services(request: Request) -> Services:
    return request.app.state.services


@dataclass
class Identity:
    install_id: str | None
    user_id: str | None
    ip: str

    @property
    def owner_key(self) -> str:
        return self.user_id or self.install_id or self.ip


async def _app_check(svc: Services, token: str | None) -> None:
    mode = svc.settings.app_check
    if mode == "off":
        return
    ok = False
    if token:
        try:
            from firebase_admin import app_check, get_app, initialize_app

            try:
                get_app()
            except ValueError:
                initialize_app()
            await asyncio.to_thread(app_check.verify_token, token)
            ok = True
        except Exception as e:  # noqa: BLE001 — any failure means "not verified"
            log.info("app check failed: %s", type(e).__name__)
    if not ok and mode == "enforce":
        raise HTTPException(401, "App Check failed")


async def _identity(svc: Services, headers, client_ip: str) -> Identity:
    await _app_check(svc, headers.get("x-firebase-appcheck"))
    install_id = headers.get("x-install-id")
    if install_id is not None and not INSTALL_ID_RE.match(install_id):
        raise HTTPException(400, "Bad X-Install-Id")
    user_id = None
    auth = headers.get("authorization", "")
    if auth.lower().startswith("bearer "):
        rec = await svc.store.get_token(sha256(auth[7:].strip()))
        if rec and rec.get("expires_at", 0) > time.time() * 1000:
            user_id = rec["user_id"]
    return Identity(install_id, user_id, client_ip)


def _ip(headers, fallback: str | None) -> str:
    # Cloud Run's front end appends the real client address last; earlier entries are whatever the client sent.
    fwd = headers.get("x-forwarded-for")
    return (fwd.split(",")[-1].strip() if fwd else fallback) or "unknown"


async def identity(request: Request, svc: Services = Depends(services)) -> Identity:
    return await _identity(svc, request.headers, _ip(request.headers, request.client.host if request.client else None))


async def owner(ident: Identity = Depends(identity), svc: Services = Depends(services)) -> Identity:
    """Endpoints that store data need to know whose it is."""
    if svc.settings.require_install_id and not ident.install_id and not ident.user_id:
        raise HTTPException(400, "Missing X-Install-Id")
    return ident


async def signed_in(ident: Identity = Depends(identity)) -> Identity:
    if not ident.user_id:
        raise HTTPException(401, "Sign in first")
    return ident


async def ws_identity(ws: WebSocket, svc: Services) -> Identity:
    return await _identity(svc, ws.headers, _ip(ws.headers, ws.client.host if ws.client else None))


def limit(svc: Services, key: str, n: int, window_s: float) -> None:
    if not svc.limiter.allow(key, n, window_s):
        raise HTTPException(429, "Too many requests. Please wait a little.")
