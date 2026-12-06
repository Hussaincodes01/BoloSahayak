"""Dialog engine for the single Sahayak agent.

It speaks the `WS /v1/voice` event contract the app renders (agent, typing, tool, slot, urgent, safety_stop,
complete) plus `route` (the router moved the chat to another service) and `draft` (a ready-to-send document).
Per turn: guardrails → router → extract slots → confirm numbers by reading them back → ask the next missing
slot → when everything is known, prepare every draft so the user is one tap from filing.

Replies are written here, not by a model. They carry light conversational texture ("Hmm…", "Achha,") and "…"
marks a short pause, which the app's voice turns into a real pause.
"""

from __future__ import annotations

import logging
import secrets
import time
from collections import deque
from typing import Protocol

from .. import nlu
from . import complexity, guard, templates
from .cache import METRICS
from .extract import free_text, rules
from .router import route_with_model
from .topics import HANG_UP, READ_BACK, RETRY, SAFETY, TOPICS, URGENT, WHICH, SlotDef, TopicDef, lang_key

log = logging.getLogger("bs.engine")

GREETING = {"hi": "Namaste! Main Sahayak hoon. Batayiye… kya hua?", "en": "Hello! I'm Sahayak. Tell me… what happened?"}
ACKS = {
    "hi": ["Achha… samajh gaya. ", "Hmm, theek hai. ", "Ji, likh liya. ", "Achha, aur… ", "Theek hai. "],
    "en": ["Okay… got it. ", "Hmm, alright. ", "Right, noted. ", "Okay, and… ", "Alright. "],
}
EMPATHY = {
    "Fraud": {"hi": "Oh… yeh sunke bura laga. Ghabraiye mat, hum saath mein jaldi karte hain. ",
              "en": "Oh… I'm sorry that happened. Don't worry, we'll move fast together. "},
    "Crop": {"hi": "Hmm… fasal ka nuksaan bahut bhaari hota hai. Chaliye, jaldi claim karte hain. ",
             "en": "Hmm… losing a crop is hard. Let's get the claim moving quickly. "},
    "Rail": {"hi": "Achha… chaliye, abhi theek karwate hain. ", "en": "Okay… let's get that fixed right away. "},
}
FRAUD_TIP = {"hi": "Ek zaroori baat… OTP ya PIN mujhe kabhi mat batayiye. ", "en": "One thing… never tell me an OTP or PIN. "}
THINK = {"hi": "Ek second… ", "en": "One second… "}
AGAIN = {"hi": "Koi baat nahi, dobara bataiye. ", "en": "No problem, please say it again. "}
SCOPE = {"hi": "Maaf kijiye, main sirf in kaamon mein madad karta hoon: online fraud, fasal ka nuksaan, aur train ki shikayat. Inme se kya hua?",
         "en": "Sorry, I can only help with online fraud, crop damage and train complaints. Which one is it?"}
CALM = {"hi": "Main aapki madad ke liye hoon. Aaram se bataiye, kya hua?", "en": "I'm here to help. Take your time: what happened?"}
SWITCH = {"hi": "Achha, ab {title} dekhte hain. Pehle wali baatein maine sambhaal ke rakhi hain. ",
          "en": "Okay, let's look at the {title} now. I've kept what you told me before. "}
DANGER = {
    "Emergency": {"hi": "Yeh khatre ki baat hai… abhi 112 par call kijiye. Main yahin hoon.", "en": "This sounds dangerous… please call 112 now. I'm right here."},
    "Women": {"hi": "Aap akeli nahi hain. 181 mahila helpline par baat kijiye. Agar abhi khatra hai to 112.",
              "en": "You're not alone. Call the women helpline 181. If you're in danger right now, call 112."},
}
URGENT_DANGER = {"Emergency": {"hi": "Khatra hai to abhi 112 par call kijiye.", "en": "If anyone is in danger, call 112 now."},
                 "Women": {"hi": "Mahila helpline 181. Khatra abhi hai to 112.", "en": "Women helpline 181. In danger right now? 112."}}
DRAFTS_READY = {"hi": "Maine aapke liye sab taiyaar kar diya hai… har cheez bas ek tap door hai.",
                "en": "I've prepared everything for you… each one is just a tap away."}
HANDOVER = {"hi": "Koi baat nahi… main aapse seedha baat karta hoon. Aaram se, apne shabdon mein bataiye.",
            "en": "That's alright… let's just talk it through. Tell me in your own words."}
UNKNOWN = "Not known"


class Extractor(Protocol):
    async def extract(self, text: str, topic: TopicDef, wanted: list[str], lang: str) -> dict[str, str]: ...


class Conversation:
    def __init__(self, agent: str, lang: str, extractor: Extractor | None = None, profile: dict | None = None,
                 escalate_ok: bool = False):
        self.lang = lang_key(lang)
        self.topic: TopicDef | None = TOPICS.get(agent)
        self.extractor = extractor
        self.profile = profile or {}
        self.filled: dict[str, str] = {}
        self.parked: dict[str, dict[str, str]] = {}
        self.active: str | None = None
        self.confirming: str | None = None
        self.started = False
        self.greeted = False
        self.complete = False
        self.asked_which = False
        self.acked = False
        self.turns = 0
        self.flags: list[str] = []
        self.live_handle: str | None = None   # Gemini Live session-resumption handle (natural voice)
        # Cost ladder: rules → cache → small model → live voice model (only for hard conversations).
        self.escalate_ok = escalate_ok
        self.escalated = False
        self.complexity = 0
        self.reasons: list[str] = []
        self.retries: dict[str, int] = {}
        self.recent: deque[str] = deque(maxlen=3)   # last few user lines, memory only: context for a voice handover
        self.last_seen = time.time()
        self._prefix = secrets.token_hex(2)
        self._n = 0

    # ------------------------------------------------------------------ events

    def _id(self) -> str:
        self._n += 1
        return f"{self._prefix}-{self._n}"

    def _ev(self, type_: str, **fields) -> dict:
        return {"type": type_, "id": fields.pop("id", None) or self._id(), **fields}

    def _say(self, text: str) -> dict:
        return self._ev("agent", text=text)

    def _ack(self) -> str:
        return ACKS[self.lang][self.turns % len(ACKS[self.lang])]

    def _slot_def(self, key: str) -> SlotDef | None:
        return next((s for s in self.topic.slots if s.key == key), None) if self.topic else None

    def greet(self) -> list[dict]:
        self.greeted = True
        text = self.topic.greeting[self.lang] if self.topic else GREETING[self.lang]
        return [self._say(text)]

    def snapshot(self) -> list[dict]:
        """Sent after a reconnect so the app's "Details so far" list matches the server."""
        if not self.topic:
            return []
        out = [self._ev("route", id="route", service=self.topic.id)]
        out += [self._ev("slot", id=f"slot-{k}", key=k, label=self._label(k), value=v, state="filled") for k, v in self.filled.items()]
        if self.active and self.active not in self.filled:
            out.append(self._ev("slot", id=f"slot-{self.active}", key=self.active, label=self._label(self.active), value="Listening…", state="active"))
        if self.complete:
            out += self._drafts()
            out.append(self._ev("complete"))
        return out

    def _label(self, key: str) -> str:
        if self.topic and self.topic.handoff_slot and key == self.topic.handoff_slot[0]:
            return self.topic.handoff_slot[1]
        sd = self._slot_def(key)
        return sd.label if sd else key

    def _fill(self, key: str, value: str) -> dict:
        value = guard.clean_value(key, value)
        self.filled[key] = value
        return self._ev("slot", id=f"slot-{key}", key=key, label=self._label(key), value=value, state="filled")

    # ------------------------------------------------------------------ turns

    async def user_text(self, raw: str) -> list[dict]:
        self.last_seen = time.time()
        check = guard.check_input(raw)
        text = check.text
        if not text:
            return []
        self.turns += 1
        self.flags += check.flags
        ev: list[dict] = []

        # 1. Safety: the phone already blocks secrets; this is the second line of defence.
        if check.secret:
            ev.append(self._ev("safety_stop", text=SAFETY[self.lang]))
            ask = self._question(self.active) if self.active else ""
            ev.append(self._say(SAFETY[self.lang].split("— ", 1)[-1].split(". ", 1)[-1] + (" " + ask if ask else "")))
            return ev
        if check.abusive and nlu.route(text) == "General":
            return [self._say(CALM[self.lang])]
        if check.out_of_scope and (self.topic is None or self.complete):
            return [self._say(SCOPE[self.lang])]
        if check.injection:
            log.info("injection-like text treated as data (turn %s)", self.turns)
        else:
            self.recent.append(nlu.scrub(text)[:300])

        ev.append(self._ev("typing"))
        for reason, pts in complexity.turn_signals(text).items():
            self.complexity += pts
            self.reasons.append(reason)

        # 2. Router: one assistant, every service. Steering text never reaches the model.
        model = None if check.injection else self.extractor
        r = await route_with_model(text, self.topic.id if self.topic else None, model)
        if r.service in ("Emergency", "Women"):
            ev.append(self._ev("urgent", text=URGENT_DANGER[r.service][self.lang]))
            tid = "emergency_112" if r.service == "Emergency" else "women_181"
            draft = templates.render(next(t for t in templates.library() if t["id"] == tid), {}, self.lang)
            if draft:
                ev.append(draft)
            ev.append(self._say(DANGER[r.service][self.lang]))
            return ev
        if self.topic is None:
            if r.service == "General":
                if self.asked_which:
                    self.complexity += 2   # still unclear after asking: a person should talk this through
                    self.reasons.append("unclear_problem")
                    if (esc := self._maybe_escalate()):
                        return ev + esc
                if not self.asked_which:
                    self.asked_which = True
                    ev.append(self._say(WHICH[self.lang]))
                    return ev + self._maybe_escalate()
                r.service = "Fraud"
            self.topic = TOPICS[r.service]
            ev.append(self._ev("route", id="route", service=self.topic.id))
        elif r.switch and r.service in TOPICS and r.service != self.topic.id and not self.confirming:
            ev += self._switch_to(TOPICS[r.service])

        if not self.started:
            ev += self._start(text)
        elif self.topic.id == "Rail" and nlu.rail_emergency(text):
            ev.append(self._ev("urgent", text=URGENT["Rail"][self.lang]))

        # 3. Read-back answer ("haan" / "nahi" / a corrected number).
        found = rules(text, self.topic, self.filled)
        if self.confirming:
            key = self.confirming
            yes = nlu.confirmation(text)
            corrected = found.get(key)
            if corrected and corrected != self.filled.get(key):
                ev.append(self._fill(key, corrected))
                ev.append(self._say(self._read_back(key)))
                return ev
            self.confirming = None
            if yes is False:
                self.filled.pop(key, None)
                self.active = key
                ev.append(self._ev("slot", id=f"slot-{key}", key=key, label=self._label(key), value="Listening…", state="active"))
                ev.append(self._say(AGAIN[self.lang] + self._question(key)))
                return ev
            found.pop(key, None)

        # 4. Model fills what the rules missed (optional, never on steering text).
        pending = [s.key for s in self.topic.slots if s.key not in self.filled and s.key not in found]
        if model and pending and (self.active in pending or not found):
            # Only ask the model when the rules missed what this turn is about (saves most calls).
            for k, v in (await model.extract(text, self.topic, pending, self.lang)).items():
                found.setdefault(k, v)
        else:
            METRICS.inc("turn_rules_only")

        # 5. The slot being asked accepts free text, "pata nahi", or stays open.
        if self.active and self.active not in found:
            sd = self._slot_def(self.active)
            if sd and sd.skippable and nlu.says_unknown(text):
                found[self.active] = UNKNOWN
            elif sd and not sd.strict and not check.injection and not (nlu.confirmation(text) is not None and len(text.split()) <= 2):
                found[self.active] = free_text(text)

        # First fraud message usually *is* the story.
        if self.topic.id == "Fraud" and "story" not in self.filled and len(text.split()) >= 8 and not check.injection:
            found.setdefault("story", free_text(text))

        newly = []
        for key, value in found.items():
            old = self.filled.get(key)
            more_detail = old is not None and value != old and value.startswith(old)  # "B2" → "B2 · 34"
            if old is None or key == self.active or more_detail:
                ev.append(self._fill(key, value))
                newly.append(key)

        for key in newly:
            sd = self._slot_def(key)
            if sd and sd.confirm and self.filled[key] != UNKNOWN:
                self.confirming = key
                self.active = None
                ev.append(self._say(THINK[self.lang] + self._read_back(key)))
                return ev

        if self.active and self.active not in self.filled:
            self.retries[self.active] = self.retries.get(self.active, 0) + 1
            if self.retries[self.active] == 2:   # missed the same detail twice: a person should talk it through
                self.complexity += complexity.THRESHOLD
                self.reasons.append(f"stuck_on_{self.active}")
            if (esc := self._maybe_escalate()):
                return ev + esc
            ev.append(self._say(RETRY[self.lang] + self._question(self.active)))
            return ev
        ev += self._ask_next()
        return ev + (self._maybe_escalate() if not self.complete else [])

    def edit_slot(self, key: str, value: str) -> list[dict]:
        """The user corrected a field by tapping it, or the app filled the hand-off slot (photos)."""
        if not self.topic:
            return []
        allowed = {s.key for s in self.topic.slots} | ({self.topic.handoff_slot[0]} if self.topic.handoff_slot else set())
        if key not in allowed:
            return []
        self.filled[key] = guard.clean_value(key, value if key == "amount" else free_text(value))
        if key == self.confirming:
            self.confirming = None
        if self.complete:
            return self._drafts()  # drafts follow the corrected value
        if key == self.active:
            self.active = None
            return self._ask_next()
        return []

    # ------------------------------------------------------------------ helpers

    def _maybe_escalate(self) -> list[dict]:
        """Hand a hard conversation to the live voice model, once. The app reconnects with the same session id,
        so everything said so far carries over."""
        if self.escalated or not self.escalate_ok or self.complexity < complexity.THRESHOLD:
            return []
        self.escalated = True
        METRICS.inc("escalated_to_voice_model")
        log.info("escalating to live voice: %s", ",".join(self.reasons))
        return [self._say(HANDOVER[self.lang]),
                self._ev("escalate", id="escalate", mode="voice", reason=",".join(sorted(set(self.reasons))))]

    def handover_note(self) -> str:
        """What the live voice model needs to carry on after an escalation (no secrets: those turns are never kept)."""
        if self.topic:
            done = ", ".join(f"{self._label(k)}={v}" for k, v in self.filled.items()) or "nothing yet"
            todo = ", ".join(s.label for s in self.topic.slots if s.required and s.key not in self.filled) or "nothing"
            head = f"Service: {self.topic.title}. Already recorded: {done}. Still needed: {todo}."
        else:
            head = "The service is not clear yet."
        said = guard.wrap_untrusted(" | ".join(self.recent)) if self.recent else ""
        return (f"[App note] This user was moved from text chat to you because the conversation got hard "
                f"({', '.join(sorted(set(self.reasons))) or 'unclear'}). {head} Do not ask again for what is recorded. "
                f"Speak warmly, one short question at a time. What they said last: {said}")

    def _switch_to(self, topic: TopicDef) -> list[dict]:
        if self.topic:
            self.parked[self.topic.id] = dict(self.filled)
        self.topic = topic
        self.filled = dict(self.parked.pop(topic.id, {}))
        self.active = self.confirming = None
        self.started = self.complete = False
        return [self._ev("route", id="route", service=topic.id),
                self._say(SWITCH[self.lang].format(title=topic.title.lower()))]

    def _start(self, text: str) -> list[dict]:
        self.started = True
        t = self.topic
        tool_id = self._id()
        ev = [self._ev("tool", id=tool_id, tool=t.opening_tool[0], action=t.opening_tool[1], state="running")]
        urgent = t.id in ("Fraud", "Crop") or (t.id == "Rail" and nlu.rail_emergency(text))
        if urgent:
            ev.append(self._ev("urgent", text=URGENT[t.id][self.lang]))
        ev.append(self._ev("tool", id=tool_id, tool=t.opening_tool[0], action=t.opening_tool[1], state="done"))
        for name, action in t.follow_tools:
            fid = self._id()
            ev.append(self._ev("tool", id=fid, tool=name, action=action, state="running"))
            ev.append(self._ev("tool", id=fid, tool=name, action=action, state="done"))
        if t.id == "Fraud" and nlu.scam_ongoing(text):
            ev.append(self._say(HANG_UP[self.lang]))
        return ev

    def _question(self, key: str) -> str:
        sd = self._slot_def(key)
        return sd.ask[self.lang] if sd else ""

    def _read_back(self, key: str) -> str:
        value = self.filled[key]
        if self.lang == "hi":
            groups = (4, 3, 3) if key == "pnr" else (4, 4, 4, 4, 4, 2)
            digits = nlu.hindi_digits(value, groups)
        else:
            digits = nlu.english_digits(value)
        return READ_BACK[self.lang].format(label=self._label(key).split(" /")[0], digits=digits)

    def _drafts(self) -> list[dict]:
        out = []
        for t in templates.select(self.topic.id, self.filled):
            d = templates.render(t, self.filled, self.lang, self.profile.get("name", ""), self.profile.get("phone", ""))
            if d:
                out.append(d)
        return out

    def _ask_next(self) -> list[dict]:
        nxt = next((s for s in self.topic.slots if s.required and s.key not in self.filled), None)
        if nxt:
            self.active = nxt.key
            prefix = self._ack()
            if not self.acked:
                self.acked = True
                prefix = EMPATHY[self.topic.id][self.lang] + (FRAUD_TIP[self.lang] if self.topic.id == "Fraud" else "")
            return [
                self._ev("slot", id=f"slot-{nxt.key}", key=nxt.key, label=nxt.label, value="Listening…", state="active"),
                self._say(prefix + nxt.ask[self.lang]),
            ]
        self.active = None
        if self.complete:
            return [self._say(self.topic.done[self.lang])]
        self.complete = True
        t = self.topic
        ev = [self._ev("tool", id="templates", tool="TOOL · TEMPLATES", action="Finding the right forms and letters", state="running")]
        drafts = self._drafts()
        ev.append(self._ev("tool", id="templates", tool="TOOL · TEMPLATES", action=f"{len(drafts)} ready to send", state="done"))
        ev += drafts
        ev.append(self._ev("tool", id="handoff", tool=t.done_tool[0], action=t.done_tool[1], state="needs_you"))
        if t.handoff_slot and t.handoff_slot[0] not in self.filled:
            key, label = t.handoff_slot
            ev.append(self._ev("slot", id=f"slot-{key}", key=key, label=label, value="Tap to add", state="active"))
        ev.append(self._say(t.done[self.lang] + " " + DRAFTS_READY[self.lang]))
        ev.append(self._ev("complete"))
        return ev


class SessionRegistry:
    """Keeps conversations for a short while so a dropped connection can resume (`?session=`)."""

    def __init__(self, ttl_s: int, max_items: int = 5000):
        self.ttl = ttl_s
        self.max = max_items
        self._items: dict[str, tuple[str, Conversation]] = {}

    def get(self, session_id: str, owner: str) -> Conversation | None:
        self._gc()
        item = self._items.get(session_id)
        return item[1] if item and item[0] == owner else None

    def put(self, session_id: str, owner: str, conv: Conversation) -> None:
        self._gc()
        if session_id in self._items and self._items[session_id][0] != owner:
            return  # someone else's id: never overwrite their conversation
        if len(self._items) >= self.max:  # memory cap: drop the oldest
            oldest = min(self._items, key=lambda k: self._items[k][1].last_seen)
            del self._items[oldest]
        self._items[session_id] = (owner, conv)

    def _gc(self) -> None:
        now = time.time()
        for k in [k for k, (_, c) in self._items.items() if now - c.last_seen > self.ttl]:
            del self._items[k]


def fixed_phrases() -> list[tuple[str, str]]:
    """Every sentence the agent says word for word (no user data in them): cached on disk and made at start-up.
    Sentences are split exactly as the app splits a reply before asking for its audio."""
    from ..voice_tts import sentences

    out: dict[tuple[str, str], None] = {}

    def add(text: str, lang: str):
        if "{" not in text:
            for s in sentences(text):
                out[(s, lang)] = None

    # Most used first: start-up spends the free TTS quota on these before the rare lines.
    for lang in ("hi", "en"):
        add(GREETING[lang], lang)
        add(WHICH[lang], lang)
        for t in TOPICS.values():
            add(t.greeting[lang], lang)
            for sd in t.slots:
                add(sd.ask[lang], lang)
            add(EMPATHY[t.id][lang] + (FRAUD_TIP[lang] if t.id == "Fraud" else "") + t.slots[0].ask[lang], lang)
        add(DRAFTS_READY[lang], lang)
    for lang in ("hi", "en"):
        for t in TOPICS.values():
            add(t.done[lang], lang)
            for sd in t.slots:
                add(RETRY[lang] + sd.ask[lang], lang)
                for a in ACKS[lang]:
                    add(a + sd.ask[lang], lang)
        for table in (THINK, AGAIN, SCOPE, CALM, HANDOVER, SAFETY, HANG_UP):
            add(table[lang], lang)
        for table in (DANGER, URGENT_DANGER, URGENT):
            for d in table.values():
                add(d[lang], lang)
    return list(out)
