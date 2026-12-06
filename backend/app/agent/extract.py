"""Slot extraction: fast rules first, Gemini (optional) for whatever the rules could not read.

The model only extracts values into a fixed schema; every value is validated again here, and the replies
the user hears are written by the dialog engine. That keeps the agent predictable and safe.
"""

from __future__ import annotations

import asyncio
import json
import logging
import re

from .. import nlu
from .topics import TopicDef

log = logging.getLogger("bs.extract")


def rules(text: str, topic: TopicDef, filled: dict[str, str]) -> dict[str, str]:
    """Every value the utterance clearly contains, for any slot of this topic."""
    out: dict[str, str] = {}
    keys = {s.key for s in topic.slots}
    if "amount" in keys:
        amount = nlu.parse_amount(text)
        if nlu.plausible_amount(amount):
            out["amount"] = nlu.format_rupees(amount)
    if "when" in keys and (when := nlu.when_of(text)):
        out["when"] = when
    if "utr" in keys and (utr := nlu.find_utr(text)):
        out["utr"] = utr
    if "method" in keys and (method := nlu.find_method(text)):
        out["method"] = method
    if "bank" in keys and (bank := nlu.find_bank(text)):
        out["bank"] = bank
    if "crop" in keys and (crop := nlu.find_crop(text)):
        prev = filled.get("crop", "")
        # "gehun" then "ole gire" → "Wheat · hailstorm" (crop names are capitalised, causes are not)
        if " · " not in crop and prev and " · " not in prev and prev != crop and prev[0].isupper() != crop[0].isupper():
            name, cause = (prev, crop) if prev[0].isupper() else (crop, prev)
            crop = f"{name} · {cause}"
        out["crop"] = crop
    if "area" in keys and (area := nlu.find_area(text)):
        out["area"] = area
    if "pnr" in keys and (pnr := nlu.find_pnr(text)):
        out["pnr"] = pnr
    if "coach" in keys and (coach := nlu.find_coach(text)):
        out["coach"] = coach
    if "train" in keys and (train := nlu.find_train(text)):
        out["train"] = train
    if "problem" in keys and "problem" not in filled and topic.id == "Rail":
        problem = nlu.rail_problem(text, out.get("coach") or filled.get("coach"))
        if problem and (len(text.split()) >= 3 or nlu.route(text) == "Rail"):
            out["problem"] = problem
    return out


def free_text(text: str) -> str:
    """A cleaned answer for free-text slots (village, bank, scammer, story)."""
    return re.sub(r"\s+", " ", nlu.scrub(text)).strip().rstrip(".")[:200]


def validate(key: str, value: str) -> str | None:
    """Re-check model output with the same rules the app uses."""
    v = value.strip()
    if not v or len(v) > 200:
        return None
    if key == "pnr":
        return nlu.find_pnr(v)
    if key == "utr":
        return nlu.find_utr(v)
    if key == "train":
        return nlu.find_train(v)
    if key == "amount":
        a = nlu.parse_amount(v)
        return nlu.format_rupees(a) if nlu.plausible_amount(a) else None
    return nlu.scrub(v)


class GeminiExtractor:
    """Gemini fills the slots the rules missed. Needs BS_GEMINI_API_KEY; times out to the rules."""

    def __init__(self, api_key: str, model: str, timeout_s: float):
        from google import genai  # imported only when a key is configured

        self._client = genai.Client(api_key=api_key)
        self._model = model
        self._timeout = timeout_s

    async def extract(self, text: str, topic: TopicDef, wanted: list[str], lang: str) -> dict[str, str]:
        if not wanted:
            return {}
        schema = {s.key: s.label for s in topic.slots if s.key in wanted}
        prompt = (
            "You read one message from an Indian user (Hindi, Hinglish or English) talking to a helper app about a "
            f"{topic.title.lower()}. Extract only values the message clearly states for these fields: {json.dumps(schema)}. "
            "Write values in short English, e.g. 'Yesterday, night', 'Rampur, Barabanki (UP)', 'State Bank of India'. "
            "Never output OTPs, PINs, CVVs, passwords or card numbers. "
            'Reply with JSON only: {"slots": {"<field>": "<value>"}}. Use {} when nothing is stated.\n\n'
            f"Message: {nlu.scrub(text)!r}"
        )
        try:
            resp = await asyncio.wait_for(
                self._client.aio.models.generate_content(
                    model=self._model, contents=prompt,
                    config={"response_mime_type": "application/json", "temperature": 0, "max_output_tokens": 300},
                ),
                timeout=self._timeout,
            )
            data = json.loads(resp.text or "{}").get("slots", {})
        except Exception as e:  # noqa: BLE001 — the rules already ran; never fail a turn because of the model
            log.info("gemini extract skipped: %s", type(e).__name__)
            return {}
        out = {}
        for k, v in data.items():
            if k in schema and isinstance(v, str) and (clean := validate(k, v)):
                out[k] = clean
        return out
