"""Dialog engine for the single Sahayak agent.

It speaks the `WS /v1/voice` event contract the app already renders (agent, typing, tool, slot, urgent,
safety_stop, complete). Per turn: safety guard → route (if the topic is unknown) → extract slots → confirm
numbers by reading them back → ask the next missing slot → hand off with a "needs you" tool card.
"""

from __future__ import annotations

import secrets
import time
from typing import Protocol

from .. import nlu
from .extract import free_text, rules
from .topics import (HANG_UP, READ_BACK, RETRY, SAFETY, TOPICS, URGENT, WHICH, SlotDef, TopicDef, lang_key)

GREETING = {"hi": "Namaste! Main Sahayak hoon. Batayiye, kya hua?", "en": "Hello! I'm Sahayak. Tell me what happened."}
ACK = {"hi": "Samajh gaya. ", "en": "Got it. "}
FRAUD_TIP = {"hi": "Ek zaroori baat: OTP ya PIN mujhe kabhi mat batayiye. ", "en": "One thing: never tell me an OTP or PIN. "}
AGAIN = {"hi": "Theek hai, dobara bataiye. ", "en": "Okay, please say it again. "}
UNKNOWN = "Not known"


class Extractor(Protocol):
    async def extract(self, text: str, topic: TopicDef, wanted: list[str], lang: str) -> dict[str, str]: ...


class Conversation:
    def __init__(self, agent: str, lang: str, extractor: Extractor | None = None):
        self.lang = lang_key(lang)
        self.topic: TopicDef | None = TOPICS.get(agent)
        self.extractor = extractor
        self.filled: dict[str, str] = {}
        self.active: str | None = None
        self.confirming: str | None = None
        self.started = False
        self.complete = False
        self.asked_which = False
        self.acked = False
        self.turns = 0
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

    def _slot_def(self, key: str) -> SlotDef | None:
        return next((s for s in self.topic.slots if s.key == key), None) if self.topic else None

    def greet(self) -> list[dict]:
        text = self.topic.greeting[self.lang] if self.topic else GREETING[self.lang]
        return [self._say(text)]

    def snapshot(self) -> list[dict]:
        """Sent after a reconnect so the app's "Details so far" list matches the server."""
        if not self.topic:
            return []
        out = [self._ev("slot", id=f"slot-{k}", key=k, label=self._label(k), value=v, state="filled") for k, v in self.filled.items()]
        if self.active and self.active not in self.filled:
            out.append(self._ev("slot", id=f"slot-{self.active}", key=self.active, label=self._label(self.active), value="Listening…", state="active"))
        if self.complete:
            out.append(self._ev("complete"))
        return out

    def _label(self, key: str) -> str:
        if self.topic and self.topic.handoff_slot and key == self.topic.handoff_slot[0]:
            return self.topic.handoff_slot[1]
        sd = self._slot_def(key)
        return sd.label if sd else key

    def _fill(self, key: str, value: str) -> dict:
        self.filled[key] = value
        return self._ev("slot", id=f"slot-{key}", key=key, label=self._label(key), value=value, state="filled")

    # ------------------------------------------------------------------ turns

    async def user_text(self, raw: str) -> list[dict]:
        self.last_seen = time.time()
        text = raw.strip()[:1000]
        if not text:
            return []
        self.turns += 1
        ev: list[dict] = []

        # 1. Safety: the phone already blocks secrets; this is the second line of defence.
        if nlu.contains_secret(text):
            ev.append(self._ev("safety_stop", text=SAFETY[self.lang]))
            ask = self._question(self.active) if self.active else ""
            ev.append(self._say(SAFETY[self.lang].split(". ", 1)[-1] + (" " + ask if ask else "")))
            return ev

        ev.append(self._ev("typing"))

        # 2. One assistant: pick the tool set from what the user said.
        if self.topic is None:
            routed = nlu.route(text)
            if routed == "General" and not self.asked_which:
                self.asked_which = True
                ev.append(self._say(WHICH[self.lang]))
                return ev
            self.topic = TOPICS["Fraud" if routed == "General" else routed]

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

        # 4. Model fills what the rules missed (optional).
        pending = [s.key for s in self.topic.slots if s.key not in self.filled and s.key not in found]
        if self.extractor and pending:
            for k, v in (await self.extractor.extract(text, self.topic, pending, self.lang)).items():
                found.setdefault(k, v)

        # 5. The slot being asked accepts free text, "pata nahi", or stays open.
        if self.active and self.active not in found:
            sd = self._slot_def(self.active)
            if sd and sd.skippable and nlu.says_unknown(text):
                found[self.active] = UNKNOWN
            elif sd and not sd.strict and not (nlu.confirmation(text) is not None and len(text.split()) <= 2):
                found[self.active] = free_text(text)

        # First fraud message usually *is* the story.
        if self.topic.id == "Fraud" and self.turns == 1 and "story" not in self.filled and len(text.split()) >= 8:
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
                ev.append(self._say(self._read_back(key)))
                return ev

        if self.active and self.active not in self.filled:
            ev.append(self._say(RETRY[self.lang] + self._question(self.active)))
            return ev
        ev += self._ask_next()
        return ev

    def edit_slot(self, key: str, value: str) -> list[dict]:
        """The user corrected a field by tapping it, or the app filled the hand-off slot (photos)."""
        if not self.topic:
            return []
        allowed = {s.key for s in self.topic.slots} | ({self.topic.handoff_slot[0]} if self.topic.handoff_slot else set())
        if key not in allowed:
            return []
        self.filled[key] = free_text(value) if key != "amount" else value.strip()[:40]
        if key == self.confirming:
            self.confirming = None
        if key == self.active and not self.complete:
            self.active = None
            return self._ask_next()
        return []

    # ------------------------------------------------------------------ helpers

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

    def _ask_next(self) -> list[dict]:
        nxt = next((s for s in self.topic.slots if s.required and s.key not in self.filled), None)
        if nxt:
            self.active = nxt.key
            prefix = ""
            if not self.acked:
                self.acked = True
                prefix = ACK[self.lang] + (FRAUD_TIP[self.lang] if self.topic.id == "Fraud" else "")
            return [
                self._ev("slot", id=f"slot-{nxt.key}", key=nxt.key, label=nxt.label, value="Listening…", state="active"),
                self._say(prefix + nxt.ask[self.lang]),
            ]
        self.active = None
        if self.complete:
            return [self._say(self.topic.done[self.lang])]
        self.complete = True
        t = self.topic
        ev = [self._ev("tool", id="handoff", tool=t.done_tool[0], action=t.done_tool[1], state="needs_you")]
        if t.handoff_slot and t.handoff_slot[0] not in self.filled:
            key, label = t.handoff_slot
            ev.append(self._ev("slot", id=f"slot-{key}", key=key, label=label, value="Tap to add", state="active"))
        ev.append(self._say(t.done[self.lang]))
        ev.append(self._ev("complete"))
        return ev


class SessionRegistry:
    """Keeps conversations for a short while so a dropped connection can resume (`?session=`)."""

    def __init__(self, ttl_s: int):
        self.ttl = ttl_s
        self._items: dict[str, tuple[str, Conversation]] = {}

    def get(self, session_id: str, owner: str) -> Conversation | None:
        self._gc()
        item = self._items.get(session_id)
        return item[1] if item and item[0] == owner else None

    def put(self, session_id: str, owner: str, conv: Conversation) -> None:
        self._gc()
        self._items[session_id] = (owner, conv)

    def _gc(self) -> None:
        now = time.time()
        for k in [k for k, (_, c) in self._items.items() if now - c.last_seen > self.ttl]:
            del self._items[k]
