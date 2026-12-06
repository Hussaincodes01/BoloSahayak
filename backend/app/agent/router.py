"""Service router for the single Sahayak agent.

Every user turn passes through `route()`. It picks which service handles the turn:
  Fraud (1930) · Crop (14447) · Rail (139) · Emergency (112) · Women (181) · General (not clear yet).
Rules decide first (fast, free, predictable). A model is asked only when the rules can't tell, and its answer
must be one of the service names above, so it can't route anywhere new.
"""

from __future__ import annotations

import re
from dataclasses import dataclass

from .. import nlu

SERVICES = ("Fraud", "Crop", "Rail", "Emergency", "Women", "General")

# Life or safety right now. Train emergencies stay with Rail (139 handles them), everything else goes to 112.
_EMERGENCY = re.compile(
    r"(?i)(?<![a-z])(bachao|help me|accident|aag lagi|fire|heart attack|saans nahi|behosh|unconscious|bleeding|khoon beh|"
    r"maar (raha|rahe|diya)|attack|chaku|knife|gun|goli|kidnap|agwa|suicide|jaan ka khatra|ambulance|police bulao)(?![a-z])")
_WOMEN = re.compile(
    r"(?i)(?<![a-z])(domestic violence|pati (\w+ ){0,3}maar|sasural|ghar (\w+ ){0,2}maar|dahej|dowry|stalk|peecha kar|chhedkhani|eve teas|"
    r"harass(ment|ing)?|molest|mahila suraksha|women helpline)(?![a-z])")


@dataclass
class Route:
    service: str
    confidence: float          # 0..1
    switch: bool = False       # True: different from the current service, and strong enough to move
    reason: str = "rules"


def _scores(text: str) -> dict[str, int]:
    t = f" {text.lower()} "
    return {
        "Fraud": sum(nlu._has_word(t, w) for w in nlu.FRAUD_WORDS),
        "Crop": sum(nlu._has_word(t, w) for w in nlu.CROP_WORDS),
        "Rail": sum(nlu._has_word(t, w) for w in nlu.RAIL_WORDS),
    }


def route(text: str, current: str | None = None) -> Route:
    scores = _scores(text)
    rail_now = current == "Rail" or scores["Rail"] > 0
    if _WOMEN.search(text) and not rail_now:
        return Route("Women", 0.9, switch=current != "Women")
    if _EMERGENCY.search(text) and not rail_now:
        return Route("Emergency", 0.95, switch=current != "Emergency")

    best_topic = nlu.route(text)   # includes the "railway refund call = scam" rule
    if best_topic == "General":
        return Route(current or "General", 0.3 if current else 0.0)
    top = scores.get(best_topic, 1)
    conf = min(1.0, 0.5 + 0.2 * top)
    if current in (None, "General"):
        return Route(best_topic, conf, switch=True)
    # Mid-conversation: words about another service move the chat only when they clearly outweigh the current one,
    # e.g. "aur haan, train mein mera phone bhi chori ho gaya" during a fraud report.
    if best_topic != current and top >= 2 and scores.get(current, 0) == 0:
        return Route(best_topic, conf, switch=True)
    return Route(current, max(conf, 0.5))


async def route_with_model(text: str, current: str | None, extractor) -> Route:
    """Rules first; when they can't tell, ask the model to pick one of SERVICES (never anything else)."""
    r = route(text, current)
    if r.service != "General" or extractor is None or not hasattr(extractor, "classify"):
        return r
    picked = await extractor.classify(text)
    if picked in SERVICES and picked != "General":
        return Route(picked, 0.6, switch=True, reason="model")
    return r
