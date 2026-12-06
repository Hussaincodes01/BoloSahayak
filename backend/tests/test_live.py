"""Natural-voice proxy with a fake Gemini Live session: tools go through the engine and guards stop bad replies."""

from types import SimpleNamespace as NS

from conftest import H


def tool(name, **args):
    return NS(tool_call=NS(function_calls=[NS(id=name, name=name, args=args)]), server_content=None, session_resumption_update=None)


def heard(text):
    return NS(tool_call=None, session_resumption_update=None, server_content=NS(
        input_transcription=NS(text=text), output_transcription=None, model_turn=None, interrupted=False, turn_complete=False))


def says(text, audio=b"\x00\x01" * 10, done=False):
    return NS(tool_call=None, session_resumption_update=None, server_content=NS(
        input_transcription=None, output_transcription=NS(text=text),
        model_turn=NS(parts=[NS(inline_data=NS(data=audio))]), interrupted=False, turn_complete=done))


class FakeModel:
    def __init__(self, script):
        self.script = script
        self.sent, self.tool_responses, self.notes = [], [], []

    async def __aenter__(self):
        return self

    async def __aexit__(self, *a):
        return False

    async def send_realtime_input(self, audio=None, text=None):
        if audio is not None:
            self.sent.append(audio)
        if text is not None:
            self.notes.append(text)

    async def send_client_content(self, turns, turn_complete=True):
        self.notes.append(turns["parts"][0]["text"])

    async def send_tool_response(self, function_responses):
        self.tool_responses += function_responses

    async def receive(self):
        while self.script:
            yield self.script.pop(0)
        import asyncio
        await asyncio.sleep(3600)


def run(client, script, frames=()):
    model = FakeModel(script)

    async def connect(settings, conv, handle):
        return model

    client.app.state.services.settings.gemini_api_key = "test"
    client.app.state.live_connect = connect
    got = []
    with client.websocket_connect("/v1/live?agent=General&lang=hi-IN", headers=H()) as ws:
        for f in frames:
            ws.send_bytes(f)
        while True:
            m = ws.receive()
            if m.get("text"):
                e = __import__("json").loads(m["text"])
                got.append(e)
                if e["type"] in ("complete", "guard"):
                    break
            elif m.get("bytes") is not None:
                got.append({"type": "audio", "n": len(m["bytes"])})
    return got, model


def test_live_closes_without_a_key(client):
    import pytest
    from starlette.websockets import WebSocketDisconnect
    with pytest.raises(WebSocketDisconnect):
        with client.websocket_connect("/v1/live", headers=H()) as ws:
            ws.receive_json()


def test_live_tools_fill_slots_and_make_drafts(client):
    got, model = run(client, [
        heard("coach B2 mein paani nahi hai, PNR 4521367890"),
        tool("set_service", service="Rail"),
        tool("record_detail", key="problem", value="No water in coach B2"),
        tool("record_detail", key="pnr", value="4521367890"),
        tool("record_detail", key="coach", value="B2"),
        says("Hmm… PNR char paanch do ek… sahi hai?", done=True),
        tool("prepare_drafts"),
    ], frames=[b"\x00\x00" * 320])
    assert any(e["type"] == "route" and e["service"] == "Rail" for e in got)
    assert any(e["type"] == "slot" and e["key"] == "pnr" and e["value"] == "452 136 7890" for e in got)
    assert any(e["type"] == "draft" and e["to"] == "139" for e in got)
    assert any(e["type"] == "audio" for e in got)
    assert model.sent  # mic audio reached the model
    assert all(r["response"].get("ok", True) for r in model.tool_responses)


def test_live_rejects_details_the_user_never_said(client):
    got, model = run(client, [
        heard("train mein paani nahi hai"),
        tool("set_service", service="Rail"),
        tool("record_detail", key="pnr", value="9999999999"),   # invented by the model
        says("Theek hai", done=True),
        tool("prepare_drafts"),
        says("bye", done=True),
        says("Call 9876543210 for help"),
    ])
    pnr = [r for r in model.tool_responses if r["name"] == "record_detail"][0]["response"]
    assert pnr["ok"] is False
    assert not any(e["type"] == "slot" and e.get("key") == "pnr" and e["state"] == "filled" for e in got)


def test_live_guard_stops_a_bad_reply(client):
    got, model = run(client, [
        heard("mere paise kat gaye"),
        says("Aap apna OTP bataiye, main check karta hoon"),
    ])
    assert got[-1]["type"] == "guard"
    assert any(e["type"] == "interrupted" for e in got)
    assert any("broke a rule" in n for n in model.notes)


def test_live_secret_said_aloud_triggers_safety_stop(client):
    got, model = run(client, [heard("mera OTP 482913 hai"), says("Ruk jaiye", done=True), says("Call 9876543210")])
    assert any(e["type"] == "safety_stop" for e in got)
    assert all("482913" not in str(e) for e in got)


def test_gemini_failure_falls_back_with_4503(client):
    import pytest
    from starlette.websockets import WebSocketDisconnect

    async def broken(settings, conv, handle):
        raise RuntimeError("quota exceeded")

    client.app.state.services.settings.gemini_api_key = "test"
    client.app.state.live_connect = broken
    with pytest.raises(WebSocketDisconnect) as e:
        with client.websocket_connect("/v1/live", headers=H()) as ws:
            ws.receive_json()
    assert e.value.code == 4503


def test_live_config_per_model_family():
    from types import SimpleNamespace

    from app.routes.live import live_config
    for model, affective, blocking in [("gemini-2.5-flash-native-audio-preview-12-2025", True, False),
                                       ("gemini-3.1-flash-live-preview", False, False), ("gemini-3.8-live", False, True)]:
        cfg = live_config(SimpleNamespace(gemini_live_model=model, gemini_voice="Aoede"), "hi")
        assert ("enable_affective_dialog" in cfg) == affective
        assert (cfg["tools"][0]["function_declarations"][0].get("behavior") == "BLOCKING") == blocking
