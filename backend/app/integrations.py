"""Outside services: login SMS, Gemini Live tokens, Google sign-in. Each is optional and imported lazily."""

from __future__ import annotations

import asyncio
import hashlib
import hmac
import json
import logging
import time
from datetime import datetime, timedelta, timezone

import httpx
from fastapi import HTTPException

from .config import Settings

log = logging.getLogger("bs.integrations")


# ------------------------------------------------------------------ SMS

async def send_otp_sms(settings: Settings, phone: str, code: str) -> None:
    text = f"{code} is your BoloSahayak login code. It expires in {settings.otp_ttl_s // 60} minutes. Never share it with anyone."
    if settings.sms_provider == "console":
        log.warning("DEV OTP for %s…%s: %s", phone[:5], phone[-2:], code)
        return
    async with httpx.AsyncClient(timeout=10) as client:
        if settings.sms_provider == "twilio":
            r = await client.post(
                f"https://api.twilio.com/2010-04-01/Accounts/{settings.twilio_sid}/Messages.json",
                data={"To": phone, "From": settings.twilio_from, "Body": text},
                auth=(settings.twilio_sid or "", settings.twilio_token or ""),
            )
        else:  # webhook: your own small function in front of MSG91 / Fast2SMS / any DLT-registered sender
            body = json.dumps({"phone": phone, "code": code, "text": text}).encode()
            sig = hmac.new((settings.sms_webhook_secret or "").encode(), body, hashlib.sha256).hexdigest()
            r = await client.post(settings.sms_webhook_url or "", content=body,
                                  headers={"content-type": "application/json", "x-bs-signature": sig})
    if r.status_code >= 300:
        log.error("SMS provider returned %s", r.status_code)
        raise HTTPException(502, "Could not send the SMS. Please try again.")


# ------------------------------------------------------------------ Gemini Live

LIVE_PROMPT = (
    "You are Sahayak, a calm voice helper for people in India. Speak the user's language (Hindi, Hinglish or English), "
    "in one or two short sentences. Help with three things only: money lost to online fraud (helpline 1930, "
    "cybercrime.gov.in), crop damage insurance claims within 72 hours (14447) and problems on trains (Rail Madad 139). "
    "Never ask for or repeat an OTP, PIN, CVV, password or card number; if the user says one, stop them. "
    "Read numbers back digit by digit. You never place calls or submit forms yourself: you prepare them and the user taps."
)


async def mint_live_token(settings: Settings, agent: str, lang: str) -> dict:
    """Single-use, short-lived Gemini Live token locked to our model and system prompt."""
    now = datetime.now(timezone.utc)
    if not settings.gemini_api_key:
        if settings.env == "dev":
            return {"token": "dev-" + hashlib.sha256(str(time.time()).encode()).hexdigest()[:24],
                    "model": "dev-stub", "expires_at": int((now + timedelta(minutes=1)).timestamp() * 1000), "ws_url": None}
        raise HTTPException(503, "Live voice is not configured")

    def _create():
        from google import genai

        client = genai.Client(api_key=settings.gemini_api_key, http_options={"api_version": "v1alpha"})
        return client.auth_tokens.create(config={
            "uses": 1,
            "expire_time": now + timedelta(minutes=30),
            "new_session_expire_time": now + timedelta(minutes=1),
            "live_connect_constraints": {
                "model": settings.gemini_live_model,
                "config": {
                    "session_resumption": {},
                    "response_modalities": ["AUDIO"],
                    "system_instruction": LIVE_PROMPT + f" Current task: {agent}. Language: {lang}.",
                },
            },
        })

    try:
        token = await asyncio.to_thread(_create)
    except Exception as e:  # noqa: BLE001
        log.error("live token failed: %s", type(e).__name__)
        raise HTTPException(502, "Could not start live voice. The app will use the standard voice.") from e
    return {"token": token.name, "model": settings.gemini_live_model,
            "expires_at": int((now + timedelta(minutes=1)).timestamp() * 1000), "ws_url": None}


# ------------------------------------------------------------------ Google sign-in

async def verify_google_id_token(settings: Settings, id_token: str) -> dict:
    if not settings.google_client_id:
        raise HTTPException(501, "Google sign-in is not configured")

    def _verify():
        from google.auth.transport import requests as grequests
        from google.oauth2 import id_token as gid

        return gid.verify_oauth2_token(id_token, grequests.Request(), settings.google_client_id)

    try:
        info = await asyncio.to_thread(_verify)
    except ValueError as e:
        raise HTTPException(401, "Google sign-in failed") from e
    if not info.get("email_verified", False):
        raise HTTPException(401, "Google account email is not verified")
    return info
