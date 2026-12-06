"""Wire format. Mirrors app/src/main/java/com/bolosahayak/app/data/remote/Dtos.kt — keep both in step."""

from __future__ import annotations

from typing import Literal

from pydantic import BaseModel, Field, field_validator

Agent = Literal["Fraud", "Crop", "Rail", "General"]
CaseStatus = Literal["Draft", "ActionNeeded", "Filed", "InProgress", "Resolved", "Open", "Done"]

PHONE_RE = r"^\+?[0-9 ]{10,15}$"


class OtpRequest(BaseModel):
    phone: str = Field(pattern=PHONE_RE)

    @field_validator("phone")
    @classmethod
    def normalise(cls, v: str) -> str:
        digits = "".join(c for c in v if c.isdigit())
        if len(digits) == 10:
            digits = "91" + digits
        if not (digits.startswith("91") and len(digits) == 12 and digits[2] in "6789"):
            raise ValueError("Enter an Indian mobile number")
        return "+" + digits


class OtpRequestResponse(BaseModel):
    request_id: str
    resend_after: int = 30


class OtpVerify(BaseModel):
    request_id: str = Field(max_length=64)
    code: str = Field(pattern=r"^\d{6}$")


class GoogleSignIn(BaseModel):
    id_token: str = Field(max_length=4096)


class User(BaseModel):
    id: str
    name: str = ""
    phone: str = ""
    language: str = "Hindi"
    state: str = ""
    district: str = ""
    guest: bool = False


class AuthResponse(BaseModel):
    token: str
    user: User


class UpdateProfile(BaseModel):
    name: str = Field(default="", max_length=80)
    phone: str = Field(default="", max_length=20)
    state: str = Field(default="", max_length=60)
    district: str = Field(default="", max_length=60)


class DeleteAccount(BaseModel):
    reason: str | None = Field(default=None, max_length=500)


class LiveTokenRequest(BaseModel):
    lang: str = Field(default="hi-IN", max_length=10)
    agent: Agent = "General"


class LiveToken(BaseModel):
    token: str
    model: str
    expires_at: int
    ws_url: str | None = None


class SlotSchema(BaseModel):
    name: str
    label: str
    type: str = "text"
    required: bool = True
    pattern: str | None = None


class AgentPack(BaseModel):
    id: str
    title: str
    helpline: str
    slots: list[SlotSchema] = []


class Helpline(BaseModel):
    number: str
    name: str
    description: str
    category: Literal["Emergency", "Money", "Farm", "Travel", "Women"]
    hours: str = "24 × 7"


class AgentConfig(BaseModel):
    version: str
    # True when the server can run natural voice (Gemini Live native audio at /v1/live).
    live_voice: bool = False
    # True when the server can speak replies with Gemini text-to-speech (POST /v1/tts).
    tts_voice: bool = False
    # "escalate": standard chat, switch to live voice (/v1/live) when the server sends an `escalate` event.
    # "always": live voice from the start. "off": never.
    live_mode: str = "off"
    helplines: list[Helpline]
    links: dict[str, str]
    agents: list[AgentPack]


class Envelope(BaseModel):
    """Hybrid post-quantum envelope (X25519 + ML-KEM-768, AES-256-GCM). See app/pq.py."""
    v: Literal[1]
    kid: str = Field(max_length=32)
    ct: str = Field(max_length=1500)
    ek: str = Field(max_length=64)
    n: str = Field(max_length=32)
    d: str = Field(max_length=48000)


class PQPublicKeys(BaseModel):
    kid: str
    suite: str
    x25519: str
    mlkem768: str
    sig_alg: str
    sig_pub: str = ""
    issued_at: int
    sig: str


class CaseUpsert(BaseModel):
    agent: Literal["Fraud", "Crop", "Rail"]
    lang: str = Field(max_length=10)
    status: CaseStatus
    slots: dict[str, str] = Field(default_factory=dict, max_length=30)
    # When present, the slots travel sealed; `slots` is then empty.
    sealed: Envelope | None = None
    deadline_at: int | None = None
    created_at: int
    device_install_id: str = Field(max_length=64)

    @field_validator("slots")
    @classmethod
    def small_values(cls, v: dict[str, str]) -> dict[str, str]:
        if any(len(k) > 40 or len(val) > 1000 for k, val in v.items()):
            raise ValueError("slot too long")
        return v


class CaseRef(BaseModel):
    id: str


class DocumentRequest(BaseModel):
    langs: list[Literal["hi", "en"]] = ["hi", "en"]


class Document(BaseModel):
    text: str
    pdf_url: str | None = None


class Report(BaseModel):
    text: str = Field(max_length=4000)
    reason: Literal["unsafe_advice", "wrong_number", "offensive", "asked_private", "other"]
    comment: str = Field(default="", max_length=1000)
    model_version: str = Field(default="", max_length=40)


class TtsRequest(BaseModel):
    text: str = Field(min_length=1, max_length=600)
    lang: str = Field(default="hi-IN", max_length=10)
    voice: Literal["female", "male"] = "female"
