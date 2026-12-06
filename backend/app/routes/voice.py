"""`WS /v1/voice?agent=&lang=&session=` — the text-level conversation socket the app's chat uses."""

from __future__ import annotations

import asyncio
import json
import logging
import re

from fastapi import APIRouter, HTTPException, WebSocket, WebSocketDisconnect

from ..agent.engine import Conversation
from ..deps import ws_identity

log = logging.getLogger("bs.voice")
router = APIRouter(prefix="/v1")

IDLE_TIMEOUT_S = 600
MAX_MESSAGE = 4096
SESSION_RE = re.compile(r"^[A-Za-z0-9-]{8,64}$")


@router.websocket("/voice")
async def voice(ws: WebSocket, agent: str = "General", lang: str = "hi-IN", session: str | None = None):
    app = ws.app
    svc = app.state.services
    try:
        ident = await ws_identity(ws, svc)
    except HTTPException:
        await ws.close(code=4401)
        return
    if svc.settings.require_install_id and not ident.install_id and not ident.user_id:
        await ws.close(code=4400)
        return
    if not svc.limiter.allow(f"ws:{ident.owner_key}", 30, 3600):
        await ws.close(code=4429)
        return
    await ws.accept()

    registry = app.state.sessions
    conv = registry.get(session, ident.owner_key) if session and SESSION_RE.match(session) else None
    resumed = conv is not None and (conv.started or conv.greeted)   # a live attempt that never got going starts fresh
    if conv is None:
        agent = agent if agent in ("Fraud", "Crop", "Rail", "General") else "General"
        s = svc.settings
        conv = Conversation(agent, lang[:10], app.state.extractor,
                            escalate_ok=bool(s.gemini_api_key and s.live_voice and s.live_mode == "escalate"))
        if session and SESSION_RE.match(session):
            registry.put(session, ident.owner_key, conv)

    async def send_all(events: list[dict]) -> None:
        for e in events:
            await ws.send_json(e)

    try:
        await send_all(conv.snapshot() if resumed else conv.greet())
        while True:
            try:
                raw = await asyncio.wait_for(ws.receive_text(), timeout=IDLE_TIMEOUT_S)
            except asyncio.TimeoutError:
                await ws.close(code=1000, reason="idle")
                return
            if len(raw) > MAX_MESSAGE:
                continue
            try:
                msg = json.loads(raw)
            except json.JSONDecodeError:
                continue  # a bad frame must never end the conversation
            if not isinstance(msg, dict):
                continue
            if not svc.limiter.allow(f"turn:{ident.owner_key}", 40, 60):
                await ws.send_json({"type": "agent", "id": "slow", "text": "Thoda dheere — ek ek karke bataiye."})
                continue
            kind = msg.get("type")
            if kind == "user_text" and isinstance(msg.get("text"), str):
                await send_all(await conv.user_text(msg["text"]))
            elif kind == "edit_slot" and isinstance(msg.get("key"), str) and isinstance(msg.get("value"), str):
                await send_all(conv.edit_slot(msg["key"][:40], msg["value"][:500]))
    except WebSocketDisconnect:
        pass
    except Exception:  # noqa: BLE001
        log.exception("voice session failed")
        try:
            await ws.close(code=1011)
        except RuntimeError:
            pass
