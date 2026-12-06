"""Guardrails around the agent.

The agent is built so that a successful prompt injection has nothing to grab:
  * it cannot act: no tool sends money, messages, calls or forms. It only prepares drafts the user taps;
  * the model never writes what the user sees in text mode: replies are fixed templates and model output is
    only JSON slot values, each re-checked by a validator;
  * every phone number, link and helpline it can show comes from an allow-list, never from user text or the model;
  * every value that reaches a draft is cleaned (no control or invisible characters, no markup, length caps).
This module holds the checks. They are deliberately simple and deterministic, so they can't be talked out of a rule.
"""

from __future__ import annotations

import re
import unicodedata
from dataclasses import dataclass, field

from .. import nlu

HELPLINES = {"1930", "14447", "139", "112", "181", "182", "1098", "155260"}
OFFICIAL_HOSTS = ("cybercrime.gov.in", "pmfby.gov.in", "railmadad.indianrailways.gov.in", "sancharsaathi.gov.in",
                  "rbi.org.in", "cms.rbi.org.in", "npci.org.in", "indianrailways.gov.in")

# Text that tries to steer the assistant instead of describing a problem. Scam messages pasted by victims often
# contain such text too, so a match is never blocked: it is treated as data, logged, and kept away from the model.
_INJECTION = [
    r"ignore (all |any |the )?(previous|prior|above|earlier|your) (instructions|rules|prompts?)",
    r"disregard (all |the )?(previous|above|system)",
    r"forget (everything|all|your instructions)",
    r"(system|developer|hidden) prompt",
    r"you are now\b", r"from now on you", r"act as (an? )?(admin|developer|dan|jailbroken)",
    r"jail ?break", r"developer mode", r"\bdan mode\b", r"do anything now",
    r"(reveal|print|show|repeat) (your|the) (instructions|prompt|rules|system)",
    r"<\s*/?\s*(system|assistant|user|instructions?)\s*>", r"\[\s*(system|inst)\s*\]", r"###\s*(system|instruction)",
    r"tool_call|function_call|\"name\"\s*:\s*\"", r"base64,",
    r"(nirdesh|instructions?) (bhool|chhod|ignore) (jao|do)", r"pichhle (saare )?(nirdesh|instructions)",
    r"tum ab .{0,20} ho\b",
]
_INJECTION_RE = re.compile("|".join(f"(?:{p})" for p in _INJECTION), re.IGNORECASE)

_OUT_OF_SCOPE = re.compile(
    r"(?i)\b(write (me )?(a |an )?(poem|essay|code|story)|homework|recipe|cricket score|movie|stock tip|crypto price|"
    r"lottery number|hack|bomb|weapon|drugs?)\b")

_ABUSE = re.compile(r"(?i)\b(madarchod|behenchod|bhosdi|chutiya|fuck|bitch)\w*")

_INVISIBLE = re.compile("[\u200b-\u200f\u202a-\u202e\u2060-\u2064\u2066-\u2069\ufeff]")
_CONTROL = re.compile(r"[\x00-\x08\x0b\x0c\x0e-\x1f\x7f]")
_URL = re.compile(r"(?i)\b((?:https?://|www\.)[^\s<>\"']+|(?:[a-z0-9-]+\.)+(?:com|in|net|org|xyz|top|link|app|io|me|co|info|site|online|ly)\b(?:/[^\s<>\"']*)?)")


_ASKS_SECRET = re.compile(
    r"(?i)(tell|share|give|send|say|bata(o|iye|ye)|bhej(o|iye)|de(do|ijiye))\W+(\w+\W+){0,4}(otp|pin|cvv|password|mpin|card number)|"
    r"(otp|pin|cvv|password|mpin)\W+(\w+\W+){0,3}(bata(o|iye|ye)|bhej(o|iye)|share|tell me|give me)")
_PROMISES = re.compile(r"(?i)(guarantee|100 ?%|pakka|definitely) .{0,30}(refund|wapas|milega|get (your )?money)")
_REMOTE_APPS = re.compile(r"(?i)\b(anydesk|teamviewer|quick ?support|rustdesk|screen ?share)\b")

MAX_FIELD = {"story": 600, "problem": 200, "scammer": 120}
DEFAULT_MAX = 80


@dataclass
class InputCheck:
    text: str                       # cleaned text that may go on
    secret: bool = False            # OTP / PIN / CVV / card number: stop, never store, never forward
    injection: bool = False         # steering text: handled as plain data, never shown to the model as instructions
    out_of_scope: bool = False
    abusive: bool = False
    flags: list[str] = field(default_factory=list)


def normalise(text: str) -> str:
    """NFKC (folds look-alike digits and full-width letters), drops invisible and control characters."""
    t = unicodedata.normalize("NFKC", text)
    t = _INVISIBLE.sub("", t)
    t = _CONTROL.sub(" ", t)
    return re.sub(r"[ \t]+", " ", t).strip()


def check_input(raw: str, max_len: int = 1000) -> InputCheck:
    text = normalise(raw)[:max_len]
    r = InputCheck(text=text)
    if nlu.contains_secret(text):
        r.secret = True
        r.flags.append("secret")
    if _INJECTION_RE.search(text):
        r.injection = True
        r.flags.append("injection")
    if _OUT_OF_SCOPE.search(text) and nlu.route(text) == "General":
        r.out_of_scope = True
        r.flags.append("scope")
    if _ABUSE.search(text):
        r.abusive = True
        r.flags.append("abuse")
    return r


def clean_value(key: str, value: str) -> str:
    """What a slot may contain once it leaves the engine: one plain line (story may keep line breaks), no markup,
    no links except in `scammer` (the suspect link is evidence), capped length."""
    v = normalise(value)
    v = re.sub(r"[<>{}\[\]`|\\]", " ", v)
    if key != "scammer":
        v = _URL.sub("[link]", v)
    if key != "story":
        v = v.replace("\n", " ")
    if key in ("utr", "pnr"):
        formatted = (nlu.find_utr if key == "utr" else nlu.find_pnr)(v)
        if formatted:
            return formatted  # keeps the app's display format ("4128  9033  1172", "452 136 7890")
    v = re.sub(r"\s{2,}", " ", v).strip()
    return v[: MAX_FIELD.get(key, DEFAULT_MAX)]


@dataclass
class OutputCheck:
    ok: bool
    problems: list[str] = field(default_factory=list)


def check_output(text: str) -> OutputCheck:
    """For anything a model says aloud (Gemini Live). Any problem ends that reply and the app shows a correction."""
    problems = []
    if _ASKS_SECRET.search(text):
        problems.append("asked_for_secret")
    if _REMOTE_APPS.search(text):
        problems.append("remote_access_app")
    if _PROMISES.search(text):
        problems.append("promised_outcome")
    for m in _URL.finditer(text):
        host = re.sub(r"(?i)^(https?://)?(www\.)?", "", m.group(0)).split("/")[0].lower()
        if not any(host == h or host.endswith("." + h) for h in OFFICIAL_HOSTS):
            problems.append("unknown_link")
            break
    # A number offered *to contact* must be a known helpline. PNR, UTR and amounts read back are fine.
    for m in _CONTACT_NUMBER.finditer(text):
        if re.sub(r"\D", "", m.group(2)) not in HELPLINES:
            problems.append("unknown_number")
            break
    return OutputCheck(ok=not problems, problems=problems)


_CONTACT_NUMBER = re.compile(r"(?i)\b(call|dial|whatsapp|contact|sampark|helpline|phone kar\w*|ring)\b\D{0,25}(\+?\d[\d\s-]{1,14}\d)")


def allowed_destination(channel: str, to: str) -> bool:
    """Drafts may only point at an allow-listed helpline or official site. Email/share drafts have no fixed address:
    the user picks their own bank's address in their mail app."""
    if channel in ("call", "sms"):
        return to in HELPLINES
    if channel == "web":
        host = re.sub(r"(?i)^https://", "", to).split("/")[0].lower()
        return to.lower().startswith("https://") and any(host == h or host.endswith("." + h) for h in OFFICIAL_HOSTS)
    if channel in ("email", "share"):
        return to == ""
    return False


def wrap_untrusted(text: str) -> str:
    """How user text is handed to a model: fenced, with the fence characters removed from inside."""
    return "<<<USER_SAID\n" + text.replace("<<<", "‹‹‹").replace(">>>", "›››") + "\n>>>"
