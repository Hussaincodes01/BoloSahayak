"""Cost and latency: caches, the cheap-first ladder and escalation to the live voice model."""

import asyncio
import json
from types import SimpleNamespace

from app.agent.cache import METRICS, TTLCache, shape
from app.agent.engine import Conversation, fixed_phrases
from app.agent.extract import GeminiExtractor
from app.agent.topics import TOPICS
from app.voice_tts import Tts, sentences, wav

from .conftest import H


def run(coro):
    return asyncio.run(coro)


class FakeModels:
    def __init__(self, answer: dict):
        self.answer = answer
        self.calls = 0
        self.configs = []

    async def generate_content(self, model, contents, config):
        self.calls += 1
        self.configs.append(config)
        if "thinking_config" in config and self.answer.get("_reject_thinking"):
            raise ValueError("thinking_config is not supported for this model")
        return SimpleNamespace(text=json.dumps({k: v for k, v in self.answer.items() if not k.startswith("_")}))


def extractor(answer: dict) -> tuple[GeminiExtractor, FakeModels]:
    ex = GeminiExtractor.__new__(GeminiExtractor)
    models = FakeModels(answer)
    ex._client = SimpleNamespace(aio=SimpleNamespace(models=models))
    ex._model, ex._timeout = "gemini-flash-lite-latest", 2
    ex._extract_cache, ex._route_cache = TTLCache(), TTLCache()
    ex._thinking = {"thinking_config": {"thinking_level": "minimal"}}
    return ex, models


def test_ttl_cache_expires_and_evicts():
    c = TTLCache(max_items=2, ttl_s=60)
    c.put("a", 1), c.put("b", 2), c.put("c", 3)
    assert c.get("a") is None and c.get("c") == 3 and len(c) == 2
    c.ttl = -1
    assert c.get("c") is None


def test_route_answers_are_cached_by_sentence_shape():
    ex, models = extractor({"service": "Fraud"})
    assert run(ex.classify("mere 5000 rupaye kat gaye")) == "Fraud"
    assert run(ex.classify("Mere 7,500 rupaye kat gaye!")) == "Fraud"   # same shape: no second call
    assert models.calls == 1
    assert shape("5000 gaye") == shape("7000 gaye")


def test_extraction_is_cached_and_minimal_thinking_is_dropped_when_rejected():
    ex, models = extractor({"bank": "SBI", "_reject_thinking": True})
    topic = TOPICS["Fraud"]
    wanted = [s.key for s in topic.slots]
    first = run(ex.extract("SBI se gaye", topic, wanted, "hi"))
    second = run(ex.extract("sbi se gaye!", topic, wanted, "hi"))
    assert first == second
    assert models.calls == 2              # one rejected try with thinking, one retry without; then cached
    assert ex._thinking is None
    assert "thinking_config" not in models.configs[-1]
    assert models.configs[-1]["max_output_tokens"] <= 200


def test_rules_only_turns_never_call_the_model():
    ex, models = extractor({})
    conv = Conversation("Rail", "hi", ex)
    conv.greet()
    run(conv.user_text("PNR 4521 890 123"))
    assert models.calls == 0


def test_hard_conversation_escalates_once_with_a_handover_note():
    conv = Conversation("Fraud", "hi", None, escalate_ok=True)
    conv.greet()
    events = run(conv.user_text("samajh nahi aaya, bahut pareshan hoon, kya karun"))
    esc = [e for e in events if e["type"] == "escalate"]
    assert len(esc) == 1 and esc[0]["mode"] == "voice"
    assert "confused" in esc[0]["reason"] and "distressed" in esc[0]["reason"]
    assert conv.escalated
    assert not [e for e in run(conv.user_text("phir se bolo, samajh nahi")) if e["type"] == "escalate"]
    note = conv.handover_note()
    assert "Still needed" in note and "Cyber fraud" in note and "pareshan" in note


def test_stuck_on_a_detail_escalates_but_not_when_disabled():
    def stuck(ok: bool):
        conv = Conversation("Rail", "hi", None, escalate_ok=ok)
        conv.greet()
        out = []
        for _ in range(3):
            out += run(conv.user_text("woh wala number"))
        return [e for e in out if e["type"] == "escalate"]

    assert stuck(True) and not stuck(False)


def test_secrets_never_reach_the_handover_note():
    conv = Conversation("Fraud", "hi", None, escalate_ok=True)
    conv.greet()
    run(conv.user_text("mera OTP 482913 hai"))
    assert "482913" not in conv.handover_note()


def test_live_model_for_escalated_sessions():
    from app.routes.live import live_config, live_model_for

    s = SimpleNamespace(gemini_live_model="gemini-3.8-live", gemini_live_model_complex="gemini-3.1-flash-live-preview",
                        gemini_voice="Aoede")
    assert live_model_for(s, SimpleNamespace(escalated=False)) == "gemini-3.8-live"
    assert live_model_for(s, SimpleNamespace(escalated=True)) == "gemini-3.1-flash-live-preview"
    cfg = live_config(s, "hi", None, "gemini-3.1-flash-live-preview")
    assert "behavior" not in json.dumps(cfg["tools"])   # 3.1 family: plain tools, no affective dialog
    assert "enable_affective_dialog" not in cfg


def test_sentences_join_short_pieces():
    assert sentences("Namaste! Main Sahayak hoon. Batayiye… kya hua?") == ["Namaste! Main Sahayak hoon.", "Batayiye… kya hua?"]
    assert sentences("Achha… samajh gaya. Kitne paise gaye?") == ["Achha… samajh gaya. Kitne paise gaye?"]


def test_fixed_phrases_cover_every_question_and_hold_no_placeholders():
    phrases = fixed_phrases()
    texts = {t for t, _ in phrases}
    assert all("{" not in t for t in texts)
    for topic in TOPICS.values():
        for slot in topic.slots:
            assert all(piece in texts for piece in sentences(slot.ask["hi"]))


class FakeAudio:
    def __init__(self):
        self.calls = 0

    async def generate(self, text):
        self.calls += 1
        await asyncio.sleep(0.01)
        return wav(b"\x01\x00" * 240)


def tts(tmp_path) -> tuple[Tts, FakeAudio]:
    t = Tts("k", "gemini-3.8-flash-tts", cache_dir=str(tmp_path), client=object())
    audio = FakeAudio()
    t._generate = lambda text, lang, voice: audio.generate(text)
    return t, audio


def test_tts_disk_cache_only_for_fixed_phrases(tmp_path):
    t, audio = tts(tmp_path)
    t.allow_disk([("Kitne paise gaye?", "hi")])
    run(t.speak("Kitne paise gaye?", "hi"))
    run(t.speak("Aapne 5000 bataye, sahi hai?", "hi"))   # holds what the user said: memory only
    assert len(list(tmp_path.glob("*.wav"))) == 1
    t2, audio2 = tts(tmp_path)                              # a restart: disk hit, no model call
    t2.allow_disk([("Kitne paise gaye?", "hi")])
    run(t2.speak("Kitne paise gaye?", "hi"))
    assert audio2.calls == 0


def test_tts_same_sentence_at_once_is_made_once(tmp_path):
    t, audio = tts(tmp_path)

    async def both():
        return await asyncio.gather(t.speak("Theek hai.", "hi"), t.speak("Theek hai.", "hi"))

    a, b = run(both())
    assert a == b and audio.calls == 1


def test_prewarm_fills_the_disk(tmp_path):
    t, audio = tts(tmp_path)
    made = run(t.prewarm(fixed_phrases()[:5]))
    assert made == 5 and len(list(tmp_path.glob("*.wav"))) == 5


def test_config_and_stats(client):
    cfg = client.get("/v1/config", headers=H()).json()
    assert cfg["live_mode"] == "off"                      # no Gemini key in tests
    METRICS.inc("route_cache")
    stats = client.get("/v1/stats").json()
    assert stats["route_cache"] >= 1 and "model_calls_saved_by_cache_pct" in stats


def test_escalation_end_to_end_text_chat_then_live_voice(client):
    """Standard chat → `escalate` → the app reconnects to /v1/live with the same session id → the 3.1 model
    gets a handover note with what was already recorded."""
    from .test_live import FakeModel

    settings = client.app.state.services.settings
    settings.gemini_api_key = "test"
    used = {}
    model = FakeModel([])

    async def connect(s, conv, handle):
        from app.routes.live import live_model_for
        used["model"] = live_model_for(s, conv)
        return model

    client.app.state.live_connect = connect
    sid = "0f8fad5b-d9cb-469f-a165-70867728950e"
    events = []
    with client.websocket_connect(f"/v1/voice?agent=Rail&lang=hi-IN&session={sid}", headers=H()) as ws:
        events.append(ws.receive_json())
        for text in ["AC kaam nahi kar raha", "woh wala number", "pata nahi kaunsa", "samajh nahi aaya"]:
            ws.send_json({"type": "user_text", "text": text})
            e = {}
            while e.get("type") not in ("agent", "escalate"):
                e = ws.receive_json()
                events.append(e)
            if e["type"] == "agent" and any(x["type"] == "escalate" for x in events):
                break
            if e["type"] == "agent" and "seedha baat" in e["text"]:
                events.append(ws.receive_json())   # the escalate event follows the handover line
                break
    assert [e for e in events if e["type"] == "escalate"]
    with client.websocket_connect(f"/v1/live?agent=Rail&lang=hi-IN&session={sid}", headers=H()) as ws:
        first = ws.receive_json()
    assert first["type"] == "route" and first["service"] == "Rail"
    assert used["model"] == "gemini-3.1-flash-live-preview"
    note = " ".join(model.notes)
    assert "[App note]" in note and "Still needed" in note
