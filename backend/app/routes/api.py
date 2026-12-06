"""REST endpoints under /v1 (see docs/API_SETUP.md for the contract)."""

from __future__ import annotations

import json
import logging
import secrets
import time

from fastapi import APIRouter, Depends, HTTPException, Query, Request, Response

from .. import nlu, pq
from ..agent.topics import TOPICS
from ..crypto import new_otp, new_token, same, sha256
from ..deps import Identity, Services, identity, limit, owner, services, signed_in
from ..integrations import mint_live_token, send_otp_sms, verify_google_id_token
from ..schemas import (PQPublicKeys, TtsRequest, AgentConfig, AgentPack, AuthResponse, CaseRef, CaseUpsert, DeleteAccount, Document, DocumentRequest,
                       GoogleSignIn, Helpline, LiveToken, LiveTokenRequest, OtpRequest, OtpRequestResponse, OtpVerify, Report,
                       SlotSchema, UpdateProfile, User)

router = APIRouter(prefix="/v1")
log = logging.getLogger("bs.api")


def now_ms() -> int:
    return int(time.time() * 1000)


# ------------------------------------------------------------------ config

HELPLINES = [
    # number, en name, hi name, en description, hi description, category
    ("1930", "Cyber fraud helpline", "साइबर फ्रॉड हेल्पलाइन", "Report money lost online. Call in the first hours.",
     "ऑनलाइन ठगी की शिकायत। पहले घंटों में कॉल करें।", "Money"),
    ("14447", "Crop insurance (PMFBY)", "फसल बीमा (PMFBY)", "Tell the insurer about crop damage within 72 hours.",
     "फसल नुकसान 72 घंटे के अंदर बताएं।", "Farm"),
    ("139", "Rail Madad", "रेल मदद", "Complaints and help on trains and stations.", "ट्रेन और स्टेशन पर शिकायत और मदद।", "Travel"),
    ("112", "Police, fire, ambulance", "पुलिस, फायर, एम्बुलेंस", "Any emergency, anywhere in India.", "भारत में कहीं भी आपात स्थिति।", "Emergency"),
    ("181", "Women helpline", "महिला हेल्पलाइन", "Support for women in distress.", "मुसीबत में महिलाओं के लिए सहायता।", "Women"),
]
LINKS = {
    "cybercrime": "https://cybercrime.gov.in",
    "pmfby": "https://pmfby.gov.in",
    "railmadad": "https://railmadad.indianrailways.gov.in",
}


@router.get("/keys", response_model=PQPublicKeys)
async def keys(response: Response, svc: Services = Depends(services)):
    """Post-quantum public keys, signed with ML-DSA-65. The app checks the signature against its pinned key."""
    response.headers["Cache-Control"] = "public, max-age=3600"
    return svc.pq.published()


@router.get("/config", response_model=AgentConfig)
async def config(request: Request, response: Response, lang: str = Query("hi", max_length=10), svc: Services = Depends(services)):
    hi = lang.lower().startswith("hi")
    response.headers["Cache-Control"] = "public, max-age=3600"
    return AgentConfig(
        version=svc.settings.version,
        live_voice=bool(svc.settings.gemini_api_key) and svc.settings.live_voice,
        tts_voice=request.app.state.tts is not None,
        live_mode=svc.settings.live_mode if (svc.settings.gemini_api_key and svc.settings.live_voice) else "off",
        helplines=[Helpline(number=n, name=hn if hi else en, description=hd if hi else ed, category=c)
                   for n, en, hn, ed, hd, c in HELPLINES],
        links=LINKS,
        agents=[AgentPack(id=t.id, title=t.title, helpline=t.helpline,
                          slots=[SlotSchema(name=s.key, label=s.label, type=s.type, required=s.required, pattern=s.pattern)
                                 for s in t.slots])
                for t in TOPICS.values()],
    )


# ------------------------------------------------------------------ cases

def _slots(svc: Services, body: CaseUpsert, ident: Identity) -> dict[str, str]:
    """Plain slots, or slots opened from the post-quantum envelope (bound to this install id)."""
    if body.sealed is None:
        if svc.settings.require_sealed_cases:
            raise HTTPException(400, "Case details must be sealed")
        return body.slots
    try:
        raw = svc.pq.open(body.sealed.model_dump(), pq.aad_for("case", ident.install_id or body.device_install_id))
        data = json.loads(raw)
    except Exception as e:  # noqa: BLE001 — wrong key, tampering or a replay from another install all look the same
        raise HTTPException(400, "Could not open sealed case") from e
    if not isinstance(data, dict) or len(data) > 30 or not all(
            isinstance(k, str) and isinstance(v, str) and len(k) <= 40 and len(v) <= 1000 for k, v in data.items()):
        raise HTTPException(422, "Invalid sealed case")
    return data


def _case_record(svc: Services, body: CaseUpsert, ident: Identity) -> dict:
    return {
        "agent": body.agent, "lang": body.lang, "status": body.status,
        "slots_enc": svc.crypto.encrypt(_slots(svc, body, ident)),
        "deadline_at": body.deadline_at, "created_at": body.created_at, "updated_at": now_ms(),
        "install_id": ident.install_id or body.device_install_id, "user_id": ident.user_id,
    }


async def _owned_case(svc: Services, case_id: str, ident: Identity) -> dict:
    if len(case_id) > 20:
        raise HTTPException(404, "No such case")
    c = await svc.store.get_case(case_id)
    mine = c is not None and (
        (ident.install_id and c.get("install_id") == ident.install_id) or (ident.user_id and c.get("user_id") == ident.user_id)
    )
    if not mine:
        raise HTTPException(404, "No such case")  # same answer for "missing" and "not yours"
    return c


@router.post("/cases", response_model=CaseRef)
async def create_case(body: CaseUpsert, ident: Identity = Depends(owner), svc: Services = Depends(services)):
    limit(svc, f"case:{ident.owner_key}", 60, 3600)
    return CaseRef(id=await svc.store.create_case(_case_record(svc, body, ident)))


@router.patch("/cases/{case_id}", response_model=CaseRef)
async def update_case(case_id: str, body: CaseUpsert, ident: Identity = Depends(owner), svc: Services = Depends(services)):
    current = await _owned_case(svc, case_id, ident)
    rec = _case_record(svc, body, ident)
    rec["install_id"] = current.get("install_id")  # ownership never moves
    rec["user_id"] = current.get("user_id") or ident.user_id
    await svc.store.update_case(case_id, rec)
    return CaseRef(id=case_id)


@router.get("/cases/{case_id}", response_model=CaseUpsert)
async def get_case(case_id: str, ident: Identity = Depends(owner), svc: Services = Depends(services)):
    c = await _owned_case(svc, case_id, ident)
    return CaseUpsert(agent=c["agent"], lang=c["lang"], status=c["status"], slots=svc.crypto.decrypt(c["slots_enc"]) or {},
                      deadline_at=c.get("deadline_at"), created_at=c["created_at"], device_install_id=c.get("install_id") or "")


@router.delete("/cases/{case_id}", status_code=204)
async def delete_case(case_id: str, ident: Identity = Depends(owner), svc: Services = Depends(services)):
    await _owned_case(svc, case_id, ident)
    await svc.store.delete_case(case_id)


LABELS = {
    "amount": ("Amount lost", "गई रकम"), "when": ("Date and time", "तारीख और समय"), "method": ("Paid using", "भुगतान का तरीका"),
    "utr": ("UTR number", "UTR नंबर"), "bank": ("Bank", "बैंक"), "scammer": ("Suspect number or link", "ठग का नंबर या लिंक"),
    "story": ("What happened", "क्या हुआ"), "crop": ("Crop and cause", "फसल और कारण"), "village": ("Village", "गाँव"),
    "area": ("Area damaged", "नुकसान का क्षेत्र"), "policy": ("Policy", "पॉलिसी"), "photos": ("Photos", "फोटो"),
    "problem": ("Problem", "समस्या"), "pnr": ("PNR", "PNR"), "train": ("Train", "ट्रेन"), "coach": ("Coach and berth", "कोच और बर्थ"),
}
TITLES = {"Fraud": ("Cyber fraud complaint", "साइबर ठगी की शिकायत"), "Crop": ("Crop loss intimation", "फसल नुकसान की सूचना"),
          "Rail": ("Rail Madad complaint", "रेल मदद शिकायत")}


@router.post("/cases/{case_id}/document", response_model=Document)
async def document(case_id: str, body: DocumentRequest, ident: Identity = Depends(owner), svc: Services = Depends(services)):
    c = await _owned_case(svc, case_id, ident)
    slots = svc.crypto.decrypt(c["slots_enc"]) or {}
    parts = []
    for lang in body.langs:
        i = 0 if lang == "en" else 1
        lines = [f"{TITLES[c['agent']][i]} — {case_id}"]
        lines += [f"{LABELS.get(k, (k, k))[i]}: {v}" for k, v in slots.items() if v]
        lines.append("Prepared with BoloSahayak. Not an official document." if i == 0
                     else "BoloSahayak से तैयार। यह सरकारी दस्तावेज़ नहीं है।")
        parts.append("\n".join(lines))
    return Document(text="\n\n".join(parts))


# ------------------------------------------------------------------ report this answer

@router.post("/report", status_code=204)
async def report(body: Report, ident: Identity = Depends(identity), svc: Services = Depends(services)):
    limit(svc, f"report:{ident.owner_key}", 30, 3600)
    await svc.store.add_report({"text": nlu.scrub(body.text), "reason": body.reason, "comment": nlu.scrub(body.comment),
                                "model_version": body.model_version, "at": now_ms()})


# ------------------------------------------------------------------ accounts (optional)

def _user_out(svc: Services, user_id: str, rec: dict) -> User:
    p = svc.crypto.decrypt(rec.get("profile_enc")) or {}
    return User(id=user_id, name=p.get("name", ""), phone=p.get("phone", ""), language=rec.get("language", "Hindi"),
                state=p.get("state", ""), district=p.get("district", ""), guest=False)


async def _issue_token(svc: Services, user_id: str) -> str:
    token = new_token()
    await svc.store.put_token(sha256(token), {"user_id": user_id, "created_at": now_ms(),
                                              "expires_at": now_ms() + svc.settings.token_ttl_days * 86_400_000})
    return token


@router.post("/auth/otp", response_model=OtpRequestResponse)
async def request_otp(body: OtpRequest, ident: Identity = Depends(identity), svc: Services = Depends(services)):
    limit(svc, f"otp-phone:{svc.crypto.lookup(body.phone)}", 5, 3600)
    limit(svc, f"otp-ip:{ident.ip}", 20, 3600)
    request_id = secrets.token_urlsafe(16)
    code = svc.settings.dev_otp_code if (svc.settings.env == "dev" and svc.settings.dev_otp_code) else new_otp()
    await svc.store.put_otp(request_id, {
        "phone_lookup": svc.crypto.lookup(body.phone), "phone_enc": svc.crypto.encrypt(body.phone),
        "code_hash": sha256(request_id + code), "expires_at": now_ms() + svc.settings.otp_ttl_s * 1000, "attempts": 0,
    })
    await send_otp_sms(svc.settings, body.phone, code)
    return OtpRequestResponse(request_id=request_id, resend_after=30)


@router.post("/auth/otp/verify", response_model=AuthResponse)
async def verify_otp(body: OtpVerify, ident: Identity = Depends(identity), svc: Services = Depends(services)):
    limit(svc, f"verify-ip:{ident.ip}", 30, 3600)
    rec = await svc.store.get_otp(body.request_id)
    if not rec or rec["expires_at"] < now_ms():
        raise HTTPException(400, "This code has expired. Ask for a new one.")
    # Count the attempt before checking the code: parallel guesses each get their own number.
    attempts = await svc.store.bump_otp_attempts(body.request_id)
    if attempts > svc.settings.otp_max_attempts:
        await svc.store.delete_otp(body.request_id)
        raise HTTPException(429, "Too many wrong codes. Ask for a new one.")
    if not same(rec["code_hash"], sha256(body.request_id + body.code)):
        raise HTTPException(400, "Wrong code")
    await svc.store.delete_otp(body.request_id)

    phone = svc.crypto.decrypt(rec["phone_enc"])
    user_id = "u_" + rec["phone_lookup"][:24]
    user = await svc.store.get_user(user_id)
    if user is None:
        user = {"profile_enc": svc.crypto.encrypt({"phone": phone}), "language": "Hindi", "created_at": now_ms()}
        await svc.store.put_user(user_id, user)
    return AuthResponse(token=await _issue_token(svc, user_id), user=_user_out(svc, user_id, user))


@router.post("/auth/google", response_model=AuthResponse)
async def google(body: GoogleSignIn, ident: Identity = Depends(identity), svc: Services = Depends(services)):
    limit(svc, f"google-ip:{ident.ip}", 30, 3600)
    info = await verify_google_id_token(svc.settings, body.id_token)
    user_id = "g_" + svc.crypto.lookup("google:" + info["sub"])[:24]
    user = await svc.store.get_user(user_id)
    if user is None:
        user = {"profile_enc": svc.crypto.encrypt({"name": info.get("name", "")}), "language": "Hindi", "created_at": now_ms()}
        await svc.store.put_user(user_id, user)
    return AuthResponse(token=await _issue_token(svc, user_id), user=_user_out(svc, user_id, user))


@router.post("/auth/logout", status_code=204)
async def logout(request: Request, svc: Services = Depends(services)):
    auth = request.headers.get("authorization", "")
    if auth.lower().startswith("bearer "):
        await svc.store.delete_token(sha256(auth[7:].strip()))


@router.get("/me", response_model=User)
async def get_me(ident: Identity = Depends(signed_in), svc: Services = Depends(services)):
    rec = await svc.store.get_user(ident.user_id)
    if rec is None:
        raise HTTPException(401, "Sign in first")
    return _user_out(svc, ident.user_id, rec)


@router.post("/me", response_model=User)
async def update_me(body: UpdateProfile, ident: Identity = Depends(signed_in), svc: Services = Depends(services)):
    rec = await svc.store.get_user(ident.user_id) or {"language": "Hindi", "created_at": now_ms()}
    profile = svc.crypto.decrypt(rec.get("profile_enc")) or {}
    # The phone number is the login identity; it changes only through a new OTP, never through this form.
    profile.update({"name": body.name.strip(), "state": body.state.strip(), "district": body.district.strip()})
    rec["profile_enc"] = svc.crypto.encrypt(profile)
    await svc.store.put_user(ident.user_id, rec)
    return _user_out(svc, ident.user_id, rec)


@router.post("/me/delete", status_code=204)
async def delete_me(body: DeleteAccount, ident: Identity = Depends(owner), svc: Services = Depends(services)):
    """'Delete my data': every case for this install and this account, the account and all its sign-ins."""
    await svc.store.delete_cases_for(ident.install_id, ident.user_id)
    if ident.user_id:
        await svc.store.delete_tokens_for(ident.user_id)
        await svc.store.delete_user(ident.user_id)


# ------------------------------------------------------------------ natural speaking voice

@router.post("/tts")
async def tts(body: TtsRequest, request: Request, ident: Identity = Depends(owner), svc: Services = Depends(services)):
    """Speaks one of Sahayak's replies with Gemini TTS. 24 kHz mono WAV. The phone falls back to its own voice on error."""
    engine = request.app.state.tts
    if engine is None:
        raise HTTPException(503, "Natural voice is off")
    limit(svc, f"tts:{ident.owner_key}", 150, 3600)
    if nlu.contains_secret(body.text):
        raise HTTPException(400, "Not speaking a secret code")
    try:
        audio = await engine.speak(body.text, body.lang, body.voice)
    except Exception as e:  # noqa: BLE001
        log.warning("tts failed: %s: %s", type(e).__name__, str(e)[:160])
        raise HTTPException(502, "Voice unavailable") from e
    return Response(audio, media_type="audio/wav", headers={"Cache-Control": "no-store"})


# ------------------------------------------------------------------ live voice token

@router.post("/live-token", response_model=LiveToken)
async def live_token(body: LiveTokenRequest, ident: Identity = Depends(owner), svc: Services = Depends(services)):
    limit(svc, f"live:{ident.owner_key}", 30, 3600)
    return LiveToken(**await mint_live_token(svc.settings, body.agent, body.lang))
