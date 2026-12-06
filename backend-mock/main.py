"""
BoloSahayak reference backend (mock).

Implements every endpoint and the WebSocket contract the Android app speaks, with in-memory data,
so you can switch the app to "live" mode and see it work end to end. Replace the bodies with your
real services (Gemini Live token service, Firestore + KMS, Cloud Run, ...); keep the JSON shapes.

Run:
    pip install -r requirements.txt
    uvicorn main:app --host 0.0.0.0 --port 8080

Then point the app at  http://<this-computer>:8080/v1/  (see docs/API_SETUP.md).
"""

import random
import re
import time
import uuid

from fastapi import FastAPI, Header, HTTPException, Request, WebSocket, WebSocketDisconnect
from pydantic import BaseModel

app = FastAPI(title="BoloSahayak mock API", version="1.0")

CASES: dict[str, dict] = {}
OTP_REQUESTS: dict[str, str] = {}  # request_id -> phone
USERS: dict[str, dict] = {}  # token -> user
REPORTS: list[dict] = []


# ----------------------------------------------------------------- request bodies (match Dtos.kt)

class LiveTokenRequest(BaseModel):
    lang: str
    agent: str


class CaseUpsert(BaseModel):
    agent: str
    lang: str
    status: str
    slots: dict[str, str]
    deadline_at: int | None = None
    created_at: int
    device_install_id: str


class DocumentRequest(BaseModel):
    langs: list[str] = ["hi", "en"]


class Report(BaseModel):
    text: str
    reason: str
    comment: str
    model_version: str


class OtpRequest(BaseModel):
    phone: str


class OtpVerify(BaseModel):
    request_id: str
    code: str


class GoogleSignIn(BaseModel):
    id_token: str


class UpdateProfile(BaseModel):
    name: str
    phone: str
    state: str
    district: str


class DeleteAccount(BaseModel):
    reason: str | None = None


def user_for(authorization: str | None) -> dict:
    token = (authorization or "").removeprefix("Bearer ").strip()
    if token not in USERS:
        raise HTTPException(401, "Sign in first")
    return USERS[token]


# ----------------------------------------------------------------- REST

@app.post("/v1/live-token")
def live_token(body: LiveTokenRequest):
    # Production: mint a single-use Gemini Live ephemeral token locked to the agent's prompt and tools.
    return {"token": uuid.uuid4().hex, "model": "live-model", "expires_at": int(time.time() * 1000) + 60_000, "ws_url": None}


@app.get("/v1/config")
def config(lang: str = "hi"):
    helplines = [
        ("1930", "Cyber fraud helpline", "Report money lost online. Call in the first hours.", "Money"),
        ("14447", "Crop insurance (PMFBY)", "Tell the insurer about crop damage within 72 hours.", "Farm"),
        ("139", "Rail Madad", "Complaints and help on trains and stations.", "Travel"),
        ("112", "Police, fire, ambulance", "Any emergency, anywhere in India.", "Emergency"),
        ("181", "Women helpline", "Support for women in distress.", "Women"),
    ]
    return {
        "version": "2026-12-01",
        "helplines": [{"number": n, "name": a, "description": d, "category": c, "hours": "24 × 7"} for n, a, d, c in helplines],
        "links": {"cybercrime": "https://cybercrime.gov.in", "pmfby": "https://pmfby.gov.in", "railmadad": "https://railmadad.indianrailways.gov.in"},
        "agents": [],
    }


@app.post("/v1/cases")
def create_case(body: CaseUpsert, x_install_id: str | None = Header(default=None)):
    case_id = f"BS-{random.randint(30000, 99999)}"
    CASES[case_id] = body.model_dump() | {"install_id": x_install_id}
    return {"id": case_id}


@app.patch("/v1/cases/{case_id}")
def update_case(case_id: str, body: CaseUpsert):
    if case_id not in CASES:
        raise HTTPException(404, "No such case")
    CASES[case_id].update(body.model_dump())
    return {"id": case_id}


@app.get("/v1/cases/{case_id}")
def get_case(case_id: str):
    if case_id not in CASES:
        raise HTTPException(404, "No such case")
    c = CASES[case_id]
    return {k: c[k] for k in ("agent", "lang", "status", "slots", "deadline_at", "created_at", "device_install_id")}


@app.post("/v1/cases/{case_id}/document")
def document(case_id: str, body: DocumentRequest):
    if case_id not in CASES:
        raise HTTPException(404, "No such case")
    lines = [f"{k}: {v}" for k, v in CASES[case_id]["slots"].items()]
    return {"text": "Complaint\n" + "\n".join(lines), "pdf_url": None}


@app.post("/v1/report", status_code=204)
def report(body: Report):
    REPORTS.append(body.model_dump())


@app.post("/v1/auth/otp")
def request_otp(body: OtpRequest):
    request_id = uuid.uuid4().hex
    OTP_REQUESTS[request_id] = body.phone
    print(f"OTP for {body.phone}: 123456")  # Production: send by SMS.
    return {"request_id": request_id, "resend_after": 30}


@app.post("/v1/auth/otp/verify")
def verify_otp(body: OtpVerify):
    phone = OTP_REQUESTS.get(body.request_id)
    if phone is None or body.code != "123456":
        raise HTTPException(400, "Wrong code")
    token = uuid.uuid4().hex
    USERS[token] = {"id": uuid.uuid4().hex[:8], "name": "", "phone": phone, "language": "Hindi", "state": "", "district": "", "guest": False}
    return {"token": token, "user": USERS[token]}


@app.post("/v1/auth/google")
def google(body: GoogleSignIn):
    raise HTTPException(501, "Verify the Google ID token here")


@app.post("/v1/auth/logout", status_code=204)
def logout(authorization: str | None = Header(default=None)):
    USERS.pop((authorization or "").removeprefix("Bearer ").strip(), None)


@app.post("/v1/me")
def update_me(body: UpdateProfile, authorization: str | None = Header(default=None)):
    user = user_for(authorization)
    user.update(body.model_dump())
    return user


@app.post("/v1/me/delete", status_code=204)
def delete_me(body: DeleteAccount, request: Request, authorization: str | None = Header(default=None)):
    install_id = request.headers.get("x-install-id")
    for case_id in [k for k, c in CASES.items() if c.get("install_id") == install_id]:
        del CASES[case_id]
    USERS.pop((authorization or "").removeprefix("Bearer ").strip(), None)


# ----------------------------------------------------------------- WS /v1/voice (text-level agent)

AGENTS = {
    "Fraud": {
        "greeting": "Namaste! Batayiye, kya hua?",
        "tool": ("TOOL · CYBER FRAUD", "Started a cyber-fraud report"),
        "urgent": "Calling 1930 in the first hours gives the best chance to stop the money.",
        "slots": [("amount", "Amount lost", "Kitne paise gaye?"), ("when", "When", "Yeh kab hua?"),
                  ("utr", "UTR / transaction ID", "UTR number bataiye."), ("bank", "Bank", "Aapka khaata kis bank mein hai?")],
        "done": "Ho gaya! Ek baar check kar lijiye.",
        "done_tool": None, "handoff": None,
    },
    "Crop": {
        "greeting": "Namaste! Fasal ko kya nuksaan hua?",
        "tool": ("TOOL · CROP CLAIM", "Started your 72-hour crop claim"),
        "urgent": "72-hour window: tell the insurer about the damage soon.",
        "slots": [("crop", "Crop · calamity", "Kaunsi fasal, aur nuksaan kis wajah se?"), ("when", "Date of loss", "Nuksaan kis din hua?"),
                  ("village", "Village", "Aapka gaon kaunsa hai?"), ("area", "Area hit", "Kitne acre mein nuksaan hua?")],
        "done": "Claim ki details taiyaar hain. Ab khet ki 3 photo lijiye.",
        "done_tool": ("TOOL · CAMERA", "Take 3 photos of the field. Tap to open"),
        "handoff": ("photos", "Photos"),
    },
    "Rail": {
        "greeting": "Namaste! Train mein kya problem hai?",
        "tool": ("TOOL · RAIL 139", "Started a Rail Madad complaint"),
        "urgent": None,
        "slots": [("problem", "Problem", "Train mein kya dikkat hai?"), ("pnr", "PNR", "PNR number bataiye — 10 number."),
                  ("coach", "Coach · berth", "Coach aur berth number?")],
        "done": "SMS taiyaar hai. Tap karke dekh lijiye aur bhejiye.",
        "done_tool": ("TOOL · SMS", "SMS to 139 is ready. Tap to send"),
        "handoff": None,
    },
}
AGENTS["General"] = AGENTS["Fraud"]


@app.websocket("/v1/voice")
async def voice(ws: WebSocket, agent: str = "General", lang: str = "hi-IN"):
    # Production: check X-Install-Id / App Check from ws.headers, then bridge to the real agent.
    await ws.accept()
    a = AGENTS.get(agent, AGENTS["General"])
    filled: dict[str, str] = {}
    n = 0
    started = False

    async def send(**event):
        nonlocal n
        n += 1
        event.setdefault("id", f"e{n}")
        await ws.send_json(event)

    async def ask_next():
        pending = [s for s in a["slots"] if s[0] not in filled]
        if pending:
            key, label, question = pending[0]
            await send(type="slot", key=key, label=label, value="Listening…", state="active")
            await send(type="agent", text=question)
            return
        if a["done_tool"]:
            await send(type="tool", tool=a["done_tool"][0], action=a["done_tool"][1], state="needs_you")
        if a["handoff"]:
            await send(type="slot", key=a["handoff"][0], label=a["handoff"][1], value="Tap to add", state="active")
        await send(type="agent", text=a["done"])
        await send(type="complete")

    await send(type="agent", text=a["greeting"])
    try:
        while True:
            msg = await ws.receive_json()
            if msg.get("type") == "edit_slot":
                filled[msg["key"]] = msg.get("value", "")
                continue
            if msg.get("type") != "user_text":
                continue
            text = (msg.get("text") or "").strip()
            # Second line of defence; the phone already blocks these before sending.
            if re.search(r"(?i)\b(otp|pin|cvv)\b.*\d{3,}", text):
                await send(type="safety_stop")
                await send(type="agent", text="Kabhi bhi OTP ya PIN mat batayiye. Chaliye, aage badhte hain.")
                continue
            await send(type="typing")
            if not started:  # first user turn: start the tool, show the urgent banner
                started = True
                tool_id = f"tool{n}"
                await send(type="tool", id=tool_id, tool=a["tool"][0], action=a["tool"][1], state="running")
                if a["urgent"]:
                    await send(type="urgent", text=a["urgent"])
                await send(type="tool", id=tool_id, tool=a["tool"][0], action=a["tool"][1], state="done")
            pending = [s for s in a["slots"] if s[0] not in filled]
            if pending:
                key, label, _ = pending[0]
                filled[key] = text  # Production: the model extracts the value (set_slot tool call).
                await send(type="slot", key=key, label=label, value=text, state="filled")
            await ask_next()
    except WebSocketDisconnect:
        pass


@app.get("/")
def health():
    return {"ok": True, "cases": len(CASES), "reports": len(REPORTS)}
