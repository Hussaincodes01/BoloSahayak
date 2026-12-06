from conftest import H, talk


def _done(events):
    assert any(e["type"] == "complete" for e in events)
    assert any(e["type"] == "tool" and e["state"] == "needs_you" for e in events)
    assert any(e["type"] == "slot" and e["state"] == "filled" for e in events)


def test_rail_contract_flow(client):
    with client.websocket_connect("/v1/voice?agent=Rail&lang=hi-IN", headers=H()) as ws:
        ev = talk(ws, ["Coach B2 mein paani nahi hai", "4521367890", "B2 34", "haan", "theek hai"])
    _done(ev)
    slots = {e["key"]: e["value"] for e in ev if e["type"] == "slot" and e["state"] == "filled"}
    assert slots["pnr"] == "452 136 7890"
    assert slots["coach"] == "B2 · 34"


def test_fraud_flow_through_single_agent(client):
    with client.websocket_connect("/v1/voice?agent=General&lang=hi-IN", headers=H()) as ws:
        ev = talk(ws, ["kal raat PhonePe pe link khola aur 5000 rupaye kat gaye SBI se",
                       "412890331172", "haan", "pata nahi", "theek hai", "theek hai", "theek hai"])
    _done(ev)
    assert any(e["type"] == "urgent" for e in ev)
    assert any(e["type"] == "tool" and "COMPLAINT" in e["tool"] for e in ev)


def test_crop_flow_hands_off_photos(client):
    with client.websocket_connect("/v1/voice?agent=Crop&lang=hi-IN", headers=H()) as ws:
        ev = talk(ws, ["kal ole se gehun ki fasal kharab ho gayi", "Rampur", "2 acre", "pata nahi", "theek hai"])
    _done(ev)
    assert any(e["type"] == "slot" and e["key"] == "photos" and e["state"] == "active" for e in ev)


def test_otp_triggers_safety_stop_and_is_never_echoed(client):
    with client.websocket_connect("/v1/voice?agent=Fraud&lang=hi-IN", headers=H()) as ws:
        ws.receive_json()
        ws.send_json({"type": "user_text", "text": "mera OTP 482913 hai"})
        ev = [ws.receive_json(), ws.receive_json()]
    assert ev[0]["type"] == "safety_stop"
    assert all("482913" not in str(e) for e in ev)


def test_bad_frames_do_not_end_the_session(client):
    with client.websocket_connect("/v1/voice?agent=Rail&lang=en-IN", headers=H()) as ws:
        ws.receive_json()
        ws.send_text("not json")
        ws.send_json(["list"])
        ws.send_json({"type": "user_text", "text": "AC not working in coach B4"})
        assert ws.receive_json()["type"] == "typing"


def test_reconnect_resumes_same_session(client):
    url = "/v1/voice?agent=Rail&lang=hi-IN&session=sess-12345678"
    with client.websocket_connect(url, headers=H()) as ws:
        talk(ws, ["Coach B2 mein paani nahi hai"])
    with client.websocket_connect(url, headers=H()) as ws:
        first = ws.receive_json()
    assert first["type"] == "route" and first["service"] == "Rail"
    # a different install cannot take over the session
    with client.websocket_connect(url, headers=H("someone-else-0002")) as ws:
        assert ws.receive_json()["type"] == "agent"
