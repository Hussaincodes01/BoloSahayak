"""Settings from environment variables (prefix BS_) or a local .env file. See .env.example."""

from __future__ import annotations

from functools import lru_cache
from typing import Literal

from pydantic import model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_prefix="BS_", env_file=".env", extra="ignore")

    env: Literal["dev", "prod"] = "dev"
    version: str = "2026-12-06"

    # Storage: "memory" for local runs and tests, "firestore" on Google Cloud.
    store: Literal["memory", "sqlite", "firestore"] = "memory"
    sqlite_path: str = "data/bolosahayak.db"   # BS_STORE=sqlite: one file on your own PC
    # A page at /connect that links the phone app to this server (used when you run the server yourself).
    connect_page: bool = False
    app_download_url: str = ""
    gcp_project: str | None = None
    firestore_database: str = "(default)"

    # 32-byte key, base64. Encrypts case slots, phone numbers and names at rest (AES-256-GCM).
    # Keep it in Secret Manager; generate with:  python -c "import os,base64;print(base64.b64encode(os.urandom(32)).decode())"
    field_key: str | None = None

    # Gemini. Without a key the agent uses the rule extractor only and /live-token returns 503 in prod.
    gemini_api_key: str | None = None
    # Small fast model for the few turns the rules can't handle (slot extraction, routing). Flash-Lite is the
    # cheapest and lowest-latency text model; answers are tiny JSON so it does as well as Flash here.
    gemini_text_model: str = "gemini-flash-lite-latest"
    # Native-audio Live model: natural voice with pauses, fillers and emotional tone ("affective dialog").
    gemini_live_model: str = "gemini-3.8-live"  # run_server.py tests and picks the best one your key can use
    gemini_voice: str = "Aoede"
    # False when no Live model works with this key: the app then uses the phone's own voice.
    live_voice: bool = True
    # Cost ladder for the standard chat: rules → cache → small text model → live voice model for hard
    # conversations only (confused, upset, stuck on a detail, several problems at once).
    # "escalate" (default) | "always" (app uses live voice from the start) | "off".
    live_mode: str = "escalate"
    gemini_live_model_complex: str = "gemini-3.1-flash-live-preview"
    # Natural speaking voice for the standard (non-live) chat: Gemini TTS instead of the phone's built-in voice.
    gemini_tts_model: str = "gemini-3.8-flash-tts"
    tts_voice: bool = True
    tts_cache_dir: str | None = None     # fixed phrases' audio kept here for good (run_server: backend/data/tts-cache)
    tts_prewarm_max: int = 40            # phrases made per start-up; the rest fill in over later runs or on first use
    llm_timeout_s: float = 3.0

    # Optional Google sign-in: the Android/web OAuth client id the ID token is issued for.
    google_client_id: str | None = None

    # Firebase App Check (Play Integrity): off → ignore, log → verify and log failures, enforce → reject.
    app_check: Literal["off", "log", "enforce"] = "off"

    # Login OTP by SMS. "console" only logs the code (dev). "twilio" or "webhook" (MSG91, Fast2SMS, … behind your URL).
    sms_provider: Literal["console", "twilio", "webhook"] = "console"
    twilio_sid: str | None = None
    twilio_token: str | None = None
    twilio_from: str | None = None
    sms_webhook_url: str | None = None
    sms_webhook_secret: str | None = None
    dev_otp_code: str | None = "123456"  # fixed code in dev only; ignored in prod

    otp_ttl_s: int = 300
    otp_max_attempts: int = 5
    token_ttl_days: int = 90
    session_ttl_s: int = 1800

    # Post-quantum keys (see app/pq.py). 96-byte and 32-byte seeds, base64, from Secret Manager.
    pq_kem_seed: str | None = None
    pq_sig_seed: str | None = None
    # Production refuses plaintext case uploads; every case must arrive in a post-quantum envelope.
    require_sealed_cases: bool = False

    require_install_id: bool = True
    privacy_url: str = "https://bolosahayak.example/privacy"
    grievance_email: str = "grievance@bolosahayak.example"

    @model_validator(mode="after")
    def _prod_checks(self) -> "Settings":
        if self.env == "prod":
            missing = [name for name, value in (("BS_FIELD_KEY", self.field_key), ("BS_PQ_KEM_SEED", self.pq_kem_seed),
                                                ("BS_PQ_SIG_SEED", self.pq_sig_seed)) if not value]
            if missing:
                raise ValueError(f"Set {', '.join(missing)} in production")
            if self.sms_provider == "console":
                raise ValueError("BS_SMS_PROVIDER=console only works in dev")
            self.dev_otp_code = None
        return self


@lru_cache
def get_settings() -> Settings:
    return Settings()
