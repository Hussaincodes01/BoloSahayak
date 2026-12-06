"""When is a conversation too hard for the cheap path?

Most turns are handled by rules (free, instant) or a cached / small-model answer. A few conversations are
genuinely hard: the user is confused or upset, keeps failing to give a detail, or describes several problems
at once. Those are escalated to a live voice model (Gemini 3.1 Flash Live by default), which listens and talks
naturally, while every detail it records still goes through the same validators.

The score is deterministic and explainable: each signal adds points; 3 points escalates once per conversation.
"""

from __future__ import annotations

import re

from .. import nlu

CONFUSED = re.compile(r"(?i)\b(samajh nahi|samjha nahi|samajh mein nahi|kya matlab|kya bol rahe|phir se bolo|dobara bolo|"
                      r"confus\w*|don'?t understand|what do you mean|repeat that|kuch samajh)\b")
DISTRESS = re.compile(r"(?i)\b(ro rah[ai]|rona aa|bahut pareshan|bahut tension|kya karun|kya karoon|madad karo|please help|"
                      r"help me please|sab khatam|barbaad|ghabra\w*|dar lag|scared|panic\w*)\b")
THRESHOLD = 3


def turn_signals(text: str) -> dict[str, int]:
    """Points this one utterance adds, by reason."""
    s: dict[str, int] = {}
    if CONFUSED.search(text):
        s["confused"] = 2
    if DISTRESS.search(text):
        s["distressed"] = 2
    if len(text.split()) > 45:
        s["long_story"] = 1
    t = f" {text.lower()} "
    services = sum(any(nlu._has_word(t, w) for w in words) for words in (nlu.FRAUD_WORDS, nlu.CROP_WORDS, nlu.RAIL_WORDS))
    if services >= 2:
        s["several_problems"] = 1
    return s
