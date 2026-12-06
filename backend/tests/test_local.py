"""Own-PC mode: SQLite store survives restarts, the /connect page, and the short key pin."""

import asyncio
import time

from fastapi.testclient import TestClient

from app import pq
from app.config import Settings
from app.main import create_app
from app.store.sqlite import SqliteStore
from conftest import H

CASE = {"agent": "Rail", "lang": "hi-IN", "status": "Open", "slots": {"pnr": "452 136 7890"},
        "created_at": int(time.time() * 1000), "device_install_id": "test-install-0001"}


def test_sqlite_store_keeps_data_across_restarts(tmp_path):
    db = str(tmp_path / "bs.db")
    s = Settings(env="dev", store="sqlite", sqlite_path=db, field_key=pq.b64(b"k" * 32))
    c1 = TestClient(create_app(s))
    cid = c1.post("/v1/cases", json=CASE, headers=H()).json()["id"]
    c2 = TestClient(create_app(Settings(env="dev", store="sqlite", sqlite_path=db, field_key=pq.b64(b"k" * 32))))
    assert c2.get(f"/v1/cases/{cid}", headers=H()).json()["slots"]["pnr"] == "452 136 7890"
    assert c2.get(f"/v1/cases/{cid}", headers=H("other-install-0002")).status_code == 404
    assert c2.post("/v1/me/delete", json={}, headers=H()).status_code == 204
    assert c2.get(f"/v1/cases/{cid}", headers=H()).status_code == 404


def test_sqlite_otp_counter(tmp_path):
    st = SqliteStore(str(tmp_path / "o.db"))

    async def run():
        await st.put_otp("r1", {"attempts": 0})
        return [await st.bump_otp_attempts("r1") for _ in range(3)], await st.bump_otp_attempts("missing")

    counts, missing = asyncio.run(run())
    assert counts == [1, 2, 3] and missing > 100


def test_connect_page_only_when_enabled():
    off = TestClient(create_app(Settings(env="dev")))
    assert off.get("/connect").status_code == 404
    on = TestClient(create_app(Settings(env="dev", connect_page=True)))
    r = on.get("/connect", headers={"host": "calm-river.trycloudflare.com", "x-forwarded-proto": "https"})
    assert r.status_code == 200 and "bolosahayak://server?url=https%3A%2F%2Fcalm-river.trycloudflare.com" in r.text
    assert on.get("/connect", headers={"host": "evil.com\"><script>"}).status_code == 400


def test_fingerprint_matches_published_key():
    import base64
    import hashlib

    k = pq.PQKeys()
    doc = k.published()
    fp = base64.urlsafe_b64encode(hashlib.sha256(pq.unb64(doc["sig_pub"])).digest()).decode().rstrip("=")
    assert k.fingerprint() == "sha256:" + fp and pq.verify(pq.unb64(doc["sig_pub"]), doc)


def test_tts_endpoint_with_fake_engine(client):
    from app.voice_tts import prepare, wav

    class FakeTts:
        async def speak(self, text, lang, voice):
            return wav(b"\x00\x00" * 2400)

    assert client.post("/v1/tts", json={"text": "Namaste"}, headers=H()).status_code == 503  # off without a key
    client.app.state.tts = FakeTts()
    r = client.post("/v1/tts", json={"text": "Kitne paise gaye?", "voice": "female"}, headers=H())
    assert r.status_code == 200 and r.headers["content-type"] == "audio/wav" and r.content[:4] == b"RIFF"
    assert client.post("/v1/tts", json={"text": "mera OTP 482913 hai"}, headers=H()).status_code == 400
    assert client.post("/v1/tts", json={"text": "x" * 601}, headers=H()).status_code == 422
    assert client.get("/v1/config", headers=H()).json()["tts_voice"] is True
    assert prepare("Oh… yeh sunke bura laga.", tags=True) == "<sigh> Oh <short pause> yeh sunke bura laga."
