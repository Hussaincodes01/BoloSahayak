"""Template library: the agent picks the right ready-to-send drafts for a finished case.

Selection is rule-based (service + facts such as the payment method), so the same facts always give the same
drafts. `find()` is the keyword search the voice model can call when the user asks for something specific
("bank ko email chahiye"). Every value is cleaned by the guard before it is placed, and every destination must
be on the allow-list, so a draft can never point a user at a number or site that came from a conversation.
"""

from __future__ import annotations

import json
import re
from functools import lru_cache
from pathlib import Path

from .. import nlu
from .guard import allowed_destination, clean_value

PATH = Path(__file__).parent / "templates" / "templates.json"
_OPTIONAL = re.compile(r"\[\[(.*?)\]\]", re.S)
_KEY = re.compile(r"\{([a-z_]+)\}")


@lru_cache(maxsize=1)
def library() -> list[dict]:
    data = json.loads(PATH.read_text(encoding="utf-8"))
    out = [t for t in data["templates"] if allowed_destination(t["channel"], t["to"])]
    if len(out) != len(data["templates"]):
        raise ValueError("a template points at a destination that is not allow-listed")
    return out


def _matches(t: dict, slots: dict[str, str]) -> bool:
    method = slots.get("method", "")
    has = t["when"].get("method_has")
    if has and not any(w.lower() in method.lower() for w in has):
        return False
    hasnt = t["when"].get("method_not")
    if hasnt and any(w.lower() in method.lower() for w in hasnt):
        return False
    return True


def select(service: str, slots: dict[str, str]) -> list[dict]:
    """Templates for this case, best first. Only one bank letter is chosen (UPI, card, or general)."""
    picked = [t for t in library() if t["service"] == service and _matches(t, slots)]
    return sorted(picked, key=lambda t: t["priority"])


def find(service: str | None, query: str, limit: int = 3) -> list[dict]:
    words = {w for w in re.split(r"\W+", query.lower()) if len(w) > 2}
    scored = []
    for t in library():
        if service and t["service"] not in (service, "Emergency", "Women"):
            continue
        hay = " ".join(t["tags"] + [t["title"]["en"].lower(), t["id"]])
        score = sum(w in hay for w in words)
        if score:
            scored.append((score, -t["priority"], t))
    return [t for *_, t in sorted(scored, key=lambda x: (x[0], x[1]), reverse=True)[:limit]]


def rail_sms(slots: dict[str, str], mobile: str = "") -> str:
    """Same format as the app's RuleNlu.railSms: one SMS of at most 160 characters."""
    problem = slots.get("problem", "")
    word = next((w for w, _, _, keys in nlu.RAIL_CATEGORIES if any(k in f" {problem.lower()} " for k in keys)), "COMPLAINT")
    pnr = re.sub(r"\D", "", slots.get("pnr", ""))
    train = slots.get("train", "").split(" ")[0]
    coach = slots.get("coach", "").split(" ·")[0].strip().upper()
    berth = slots.get("coach", "").split("· ")[1].strip() if "· " in slots.get("coach", "") else ""
    train_no = re.sub(r"\D", "", train) or train
    head = f"{word}: " + (f"PNR {pnr}, " if pnr else "") + (f"Tr {train_no}, " if train else "")
    head += f"Coach {coach}" + (f", Berth {berth}" if berth else "") + ". "
    mob = re.sub(r"\D", "", mobile)[-10:]
    tail = f". Mob {mob}" if mob else "."
    room = 160 - len(head) - len(tail)
    line = problem.strip().rstrip(".")
    if len(line) > room:
        line = line[: room - 1].rstrip() + "…"
    return head + line + tail


def render(t: dict, slots: dict[str, str], lang: str = "hi", name: str = "", phone: str = "") -> dict | None:
    """A draft event for the app, or None when a required detail is missing."""
    values = {k: clean_value(k, v) for k, v in slots.items() if v and v != "Not known"}
    if any(k not in values for k in t["requires"]):
        return None
    values["name"] = clean_value("name", name) or "(your name)"
    values["phone"] = clean_value("phone", phone) or "(your mobile number)"
    if t["id"] == "rail_139_sms":
        values["rail_sms"] = rail_sms(values, phone)

    def fill(text: str) -> str:
        def optional(m: re.Match) -> str:
            inner = m.group(1)
            return inner if all(k in values for k in _KEY.findall(inner)) else ""
        text = _OPTIONAL.sub(optional, text)
        return _KEY.sub(lambda m: values.get(m.group(1), ""), text).strip()

    def pick(d: dict) -> str:
        return d.get(lang) or d["en"]

    fields = [{"label": label, "value": fill(v)} for label, v in t.get("fields", [])]
    return {
        "type": "draft",
        "id": f"draft-{t['id']}",
        "template": t["id"],
        "service": t["service"],
        "channel": t["channel"],
        "to": t["to"],
        "title": pick(t["title"]),
        "action": pick(t["action"]),
        "subject": fill(t.get("subject", "")),
        "body": fill(pick(t["body"])),
        "fields": [f for f in fields if f["value"]],
        "primary": t["priority"] == 0,
    }
