import os

os.environ.setdefault("BS_ENV", "dev")

import pytest
from fastapi.testclient import TestClient

from app.config import Settings
from app.main import create_app


@pytest.fixture
def client():
    settings = Settings(env="dev", field_key=None, sms_provider="console", dev_otp_code="123456")
    return TestClient(create_app(settings))


def H(install="test-install-0001", token=None):
    h = {"x-install-id": install}
    if token:
        h["authorization"] = f"Bearer {token}"
    return h


def talk(ws, answers, max_events=200):
    """Send answers one by one (like BackendContractTest) and collect every event until `complete`."""
    events = [ws.receive_json()]  # greeting
    for text in answers:
        if any(e["type"] == "complete" for e in events):
            break
        ws.send_json({"type": "user_text", "text": text})
        while True:
            e = ws.receive_json()
            events.append(e)
            if e["type"] in ("agent", "complete") or len(events) > max_events:
                break
    # drain a trailing `complete` that follows the last agent line
    if not any(e["type"] == "complete" for e in events):
        ws.send_json({"type": "user_text", "text": "theek hai"})
        for _ in range(10):
            e = ws.receive_json()
            events.append(e)
            if e["type"] in ("agent", "complete"):
                break
    return events
