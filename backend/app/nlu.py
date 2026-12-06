"""
Rule NLU shared by the voice agent and the safety guard.

Python port of the app's `core/nlu/RuleNlu.kt`, with three fixes that also went into the app:
  * a postal "PIN code" (6 digits, e.g. 226001) is no longer mistaken for a bank PIN;
  * amounts prefer the number next to a money word, so "kal raat 10 baje 5000 kat gaye" is 5000, not 10;
  * spoken-number amounts need a multiplier or money word, so "paise wapas dila do" is not ₹2.
"""

from __future__ import annotations

import re
from datetime import datetime, timedelta, timezone

IST = timezone(timedelta(hours=5, minutes=30))

# ------------------------------------------------------------------ routing

FRAUD_WORDS = [
    "paise", "paisa", "rupaye", "rupay", "rupees", "kat gaye", "kat gaya", "katt", "upi", "fraud", "scam", "thagi", "thag",
    "kyc", "bank", "phonepe", "phone pe", "gpay", "google pay", "paytm", "debit", "loan", "lottery", "job", "link", "refund",
    "पैसे", "ठग", "धोखा",
]
CROP_WORDS = [
    "fasal", "crop", "kheti", "khet", "wheat", "gehu", "gehun", "dhan", "paddy", "rice", "sarson", "ola", "ole", "hail",
    "barish", "baarish", "rain", "flood", "baadh", "insurance", "bima", "pmfby", "kisan", "sukha", "drought", "toofan",
    "फसल", "खेत", "ओले",
]
RAIL_WORDS = [
    "train", "rail", "coach", "dabba", "dibba", "seat", "berth", "pnr", "tte", "station", "pantry", "toilet", "bedroll",
    "reservation", "platform", "ट्रेन", "डिब्बा",
]


def _has_word(text: str, word: str) -> bool:
    """Latin keywords must start a word ("rain" is not in "train"); Hindi keywords match as substrings,
    because Devanagari vowel signs break regex word boundaries."""
    if not word.isascii():
        return word in text
    return re.search(r"(?<![a-z])" + re.escape(word.strip()), text) is not None


def route(utterance: str) -> str:
    """Fraud | Crop | Rail | General — the single Sahayak agent picks its tool set from this."""
    t = f" {utterance.lower()} "
    # A "railway refund" call asking for a code or link is a scam, not a rail complaint.
    if any(w in t for w in ("refund", "kyc", "otp")) and any(w in t for w in ("call", "link", "message", "sms")):
        return "Fraud"
    scores = {
        "Fraud": sum(_has_word(t, w) for w in FRAUD_WORDS),
        "Crop": sum(_has_word(t, w) for w in CROP_WORDS),
        "Rail": sum(_has_word(t, w) for w in RAIL_WORDS),
    }
    best = max(scores, key=scores.get)
    return best if scores[best] else "General"


# ------------------------------------------------------------------ safety guard

_SECRET_WORD = re.compile(r"(?i)(\botp\b|o\.t\.p|\bpin\b|\bcvv\b|password|\bmpin\b|ओटीपी|पिन)")
_POSTAL_PIN = re.compile(r"(?i)\bpin\s*-?\s*code\b|\bpincode\b|पिन\s*कोड")
_DIGIT_RUN = re.compile(r"\d(?:[ -]?\d){3,}")
_CARD = re.compile(r"(?<!\d)(?:\d[ -]?){15}\d(?!\d)")


def contains_secret(utterance: str) -> bool:
    """OTP / PIN / CVV said with digits, or a full 16-digit card number. These are never stored."""
    spoken = digits_from_words(utterance)
    if _CARD.search(spoken):
        return True
    if not _DIGIT_RUN.search(spoken):
        return False
    # "Mera pin code 226001 hai" is an address, not a secret — unless an OTP/CVV word is also there.
    without_postal = _POSTAL_PIN.sub(" ", utterance)
    return bool(_SECRET_WORD.search(without_postal))


def scrub(text: str) -> str:
    """Replaces any 4+ digit run with •••• so it can never reach logs, reports or the model."""
    return _DIGIT_RUN.sub("••••", text)


_ONGOING = ["abhi call", "line pe", "line par", "call pe hai", "still on call", "phone pe hai", "baat kar raha", "abhi bhi"]


def scam_ongoing(utterance: str) -> bool:
    return any(w in utterance.lower() for w in _ONGOING)


_RAIL_EMERGENCY = ["hurt", "chot", "bleeding", "khoon", "behosh", "unconscious", "heart", "doctor", "medical", "bimar", "bimari",
                   "unsafe", "chhed", "chhedkhani", "harass", "harassment", "harassing", "chori", "theft", "fight", "ladai", "aag", "fire"]


def rail_emergency(utterance: str) -> bool:
    t = utterance.lower()
    # Whole words only: "aag" (fire) must not fire on "aage" (ahead).
    return any(re.search(rf"(?<![a-z]){re.escape(w)}(?![a-z])", t) for w in _RAIL_EMERGENCY)


# ------------------------------------------------------------------ numbers

_UNITS = {
    "ek": 1, "do": 2, "teen": 3, "char": 4, "chaar": 4, "paanch": 5, "panch": 5, "chhe": 6, "che": 6, "chah": 6,
    "saat": 7, "sat": 7, "aath": 8, "nau": 9, "das": 10, "gyarah": 11, "barah": 12, "terah": 13, "chaudah": 14,
    "pandrah": 15, "solah": 16, "satrah": 17, "atharah": 18, "unnis": 19, "bees": 20, "tees": 30, "chalis": 40,
    "pachas": 50, "saath": 60, "sattar": 70, "assi": 80, "nabbe": 90,
    "one": 1, "two": 2, "three": 3, "four": 4, "five": 5, "six": 6, "seven": 7, "eight": 8, "nine": 9, "ten": 10,
    "zero": 0, "shunya": 0,
}
_MULT = {"sau": 100, "hundred": 100, "hazaar": 1000, "hazar": 1000, "thousand": 1000, "lakh": 100_000, "lac": 100_000,
         "crore": 10_000_000}
_FRACTIONS = {"dedh": 1.5, "dhai": 2.5, "sawa": 1.25, "aadha": 0.5}
_MONEY_WORDS = ("rupaye", "rupay", "rupees", "rupee", "rs", "₹", "inr", "paise", "kat", "debit", "gaye", "gaya")
_NUM = re.compile(r"(?i)(₹|rs\.?|inr)?\s*(\d[\d,]*(?:\.\d+)?)\s*(hazaar|hazar|thousand|lakh|lac|k)?\b")


def parse_amount(utterance: str) -> int | None:
    """'₹5,000' / '5000 rupaye' / 'paanch hazaar' / 'dedh lakh' → rupees. None when no amount is said."""
    t = utterance.lower()
    best: tuple[int, int] | None = None  # (score, value)
    for m in _NUM.finditer(t):
        raw = m.group(2).replace(",", "")
        try:
            base = float(raw)
        except ValueError:
            continue
        mult = {"hazaar": 1000, "hazar": 1000, "thousand": 1000, "k": 1000, "lakh": 100_000, "lac": 100_000}.get((m.group(3) or "").lower(), 1)
        value = int(base * mult)
        after = t[m.end(): m.end() + 14]
        score = 0
        if m.group(1):
            score += 3
        if m.group(3):
            score += 2
        if any(w in after for w in _MONEY_WORDS):
            score += 2
        if re.match(r"\s*(baje|bje|o'?clock|pm|am|tarikh|date|acre|bigha|minute|min|ghante)", after):
            score -= 5  # a time, date or area, not money
        before = t[max(0, m.start() - 16): m.start()]
        if re.search(r"(pin\s*-?\s*code|pincode|pnr|utr|ref|coach|berth|seat|train|account|a/c|mobile|number)\W*$", before):
            score -= 5  # an identifier, not money
        digits = re.sub(r"\D", "", raw)
        if len(digits) >= 10:
            score -= 5  # phone number, PNR or UTR
        if best is None or (score, value) > best:
            best = (score, value)
    if best is not None and best[0] >= 0:
        return best[1]

    # Spoken numbers: only when a multiplier ("hazaar") or a money word is said.
    words = re.split(r"[^a-z]+", t)
    if not any(w in _MULT for w in words) and not any(w in t for w in ("rupaye", "rupay", "rupees")):
        return None
    total, current, fraction, found = 0.0, 0, None, False
    for w in words:
        if w in _FRACTIONS:
            fraction, found = _FRACTIONS[w], True
        elif w in _UNITS:
            current += _UNITS[w]
            found = True
        elif w in _MULT:
            total += (fraction if fraction is not None else (current or 1)) * _MULT[w]
            current, fraction, found = 0, None, True
    return int(total + current) if found and (total + current) > 0 else None


def plausible_amount(amount: int | None) -> bool:
    return amount is not None and 1 <= amount <= 500_000_000


def format_rupees(amount: int) -> str:
    s = str(amount)
    if len(s) <= 3:
        return f"₹{s}"
    last3, rest = s[-3:], s[:-3]
    groups = []
    while len(rest) > 2:
        groups.insert(0, rest[-2:])
        rest = rest[:-2]
    if rest:
        groups.insert(0, rest)
    return "₹" + ",".join(groups) + "," + last3


_DIGIT_WORDS = {
    "zero": "0", "shunya": "0", "shoonya": "0", "ek": "1", "one": "1", "do": "2", "two": "2", "teen": "3", "three": "3",
    "char": "4", "chaar": "4", "four": "4", "paanch": "5", "panch": "5", "five": "5", "chhe": "6", "chheh": "6", "six": "6",
    "saat": "7", "seven": "7", "aath": "8", "eight": "8", "nau": "9", "nine": "9",
}


def digits_from_words(utterance: str) -> str:
    """'nau aath saat' → '987'; other words are kept."""
    out: list[str] = []
    run = ""
    for token in utterance.split():
        d = _DIGIT_WORDS.get(token.lower().strip(",.-"))
        if d is not None:
            run += d
        else:
            if run:
                out.append(run)
                run = ""
            out.append(token)
    if run:
        out.append(run)
    return " ".join(out)


def _digit_runs(utterance: str) -> list[str]:
    return [re.sub(r"\D", "", m.group()) for m in re.finditer(r"\d[\d\s-]*\d", digits_from_words(utterance))]


def find_pnr(utterance: str) -> str | None:
    """First 10-digit number → '452 136 7890'."""
    for d in _digit_runs(utterance):
        if len(d) == 10:
            return f"{d[:3]} {d[3:6]} {d[6:]}"
    return None


def find_utr(utterance: str) -> str | None:
    """UPI UTR is 12 digits; bank references 10–22. Formatted in groups of 4: '4128  9033  1172'."""
    for d in sorted(_digit_runs(utterance), key=len, reverse=True):
        if 12 <= len(d) <= 22:
            return "  ".join(d[i:i + 4] for i in range(0, len(d), 4))
    return None


def find_train(utterance: str) -> str | None:
    m = re.search(r"(?<!\d)(\d{5})(?!\d)", digits_from_words(utterance))
    return m.group(1) if m else None


_COACH = re.compile(r"(?i)\b(?:coach|dabba|dibba|bogi)?\s*([abcdeghms]\d{1,2}|[bm]\d{1,2}|e\d|cc\d?|ec\d?|sl\d{0,2}|gen|d\d{1,2})\b")
_BERTH = re.compile(r"(?i)(?:berth|seat|sit)\s*(?:no\.?|number|num)?\s*(\d{1,3})")


def find_coach(utterance: str) -> str | None:
    """'Coach B2 mein' → 'B2'; 'B2, berth 34' / 'B2 34' → 'B2 · 34'."""
    m = _COACH.search(utterance)
    if not m:
        return None
    coach = m.group(1).upper()
    berth = _BERTH.search(utterance)
    if berth is None:
        after = re.match(r"\s*[,·-]?\s*(\d{1,3})(?!\d)", utterance[m.end():])
        berth_no = after.group(1) if after else None
    else:
        berth_no = berth.group(1)
    return f"{coach} · {berth_no}" if berth_no else coach


_YES = ["haan", "han", "ha", "haanji", "ji", "sahi", "yes", "correct", "theek", "thik", "bilkul", "right", "ok", "okay"]
_NO = ["nahi", "nahin", "nai", "galat", "no", "wrong", "mat"]


def confirmation(utterance: str) -> bool | None:
    t = f" {utterance.lower()} "
    if any(re.search(rf"\b{w}\b", t) for w in _NO):
        return False
    if any(re.search(rf"\b{w}\b", t) for w in _YES):
        return True
    return None


def hindi_digits(value: str, groups: tuple[int, ...] = (4, 3, 3)) -> str:
    """'4521367890' → 'char-paanch-do-ek, teen-chheh-saat, aath-nau-shoonya' (read-back)."""
    words = ["shoonya", "ek", "do", "teen", "char", "paanch", "chheh", "saat", "aath", "nau"]
    d = re.sub(r"\D", "", value)
    parts, i = [], 0
    for g in groups:
        if i >= len(d):
            break
        parts.append("-".join(words[int(c)] for c in d[i:i + g]))
        i += g
    if i < len(d):
        parts.append("-".join(words[int(c)] for c in d[i:]))
    return ", ".join(parts)


def english_digits(value: str) -> str:
    return " ".join(re.sub(r"\D", "", value))


# ------------------------------------------------------------------ dates

def when_of(utterance: str, now: datetime | None = None) -> str | None:
    """'kal raat' → 'Yesterday, night'; 'parso shaam' → '4 Dec, evening'. None when no day is said."""
    t = utterance.lower()
    now = now or datetime.now(IST)
    part = next((p for words, p in (
        (("subah", "morning"), "morning"), (("dopahar", "afternoon"), "afternoon"),
        (("shaam", "evening"), "evening"), (("raat", "night"), "night"),
    ) if any(w in t for w in words)), None)
    time = re.search(r"(\d{1,2})(?:[:.](\d{2}))?\s*(baje|bje|am|pm)", t)
    clock = None
    if time:
        h = int(time.group(1))
        mnt = time.group(2) or "00"
        suffix = time.group(3)
        if suffix == "pm" or (suffix in ("baje", "bje") and part in ("evening", "night") and h < 12):
            h = h + 12 if h < 12 else h
        clock = f"{(h - 1) % 12 + 1}:{mnt} {'PM' if h >= 12 else 'AM'}"
    if re.search(r"\bparso\b", t):
        day = -2
    elif re.search(r"\b(kal|yesterday)\b", t):
        day = -1
    elif re.search(r"\b(aaj|today|abhi|just now)\b", t):
        day = 0
    else:
        m = re.search(r"\b(\d{1,2})\s*(tarikh|date|jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)", t)
        if not m:
            return clock
        month = now.strftime("%b") if m.group(2) in ("tarikh", "date") else m.group(2).title()
        detail = clock or part
        return f"{int(m.group(1))} {month}" + (f", {detail}" if detail else "")
    detail = clock or part
    label = {0: "Today", -1: "Yesterday"}.get(day) or (now + timedelta(days=day)).strftime("%-d %b")
    return label + (f", {detail}" if detail else "")


# ------------------------------------------------------------------ crop

CROPS = {
    ("gehun", "gehu", "wheat"): "Wheat", ("dhan", "chawal", "paddy", "rice"): "Paddy", ("ganna", "sugarcane"): "Sugarcane",
    ("sarson", "mustard"): "Mustard", ("kapas", "cotton"): "Cotton", ("makka", "maize", "corn"): "Maize",
    ("chana", "gram"): "Gram", ("soyabean", "soybean"): "Soybean", ("bajra", "millet"): "Bajra", ("aloo", "potato"): "Potato",
}
CAUSES = {
    ("ole", "ola", "hail", "olavrishti"): "hailstorm", ("baadh", "flood", "paani bhar", "jalbharav"): "flood",
    ("barish", "baarish", "rain"): "heavy rain", ("toofan", "aandhi", "storm", "cyclone"): "storm",
    ("sukha", "drought"): "drought", ("keede", "keeda", "pest", "insect"): "pests", ("aag", "fire", "bijli"): "fire / lightning",
    ("bhooskhalan", "landslide"): "landslide", ("badal fata", "cloudburst"): "cloudburst",
}
LOCALISED = {"hailstorm", "flood", "landslide", "cloudburst", "fire / lightning"}


def find_crop(utterance: str) -> str | None:
    t = utterance.lower()
    crop = next((v for k, v in CROPS.items() if any(w in t for w in k)), None)
    cause = next((v for k, v in CAUSES.items() if any(w in t for w in k)), None)
    if crop and cause:
        return f"{crop} · {cause}"
    return crop or cause


def find_area(utterance: str) -> str | None:
    m = re.search(r"(?i)(\d+(?:\.\d+)?|ek|do|teen|char|paanch|aadha|dedh|dhai)\s*(acre|ekad|bigha|hectare)", utterance)
    if not m:
        return None
    n = m.group(1)
    n = {"ek": "1", "do": "2", "teen": "3", "char": "4", "paanch": "5", "aadha": "0.5", "dedh": "1.5", "dhai": "2.5"}.get(n.lower(), n)
    unit = {"ekad": "acre"}.get(m.group(2).lower(), m.group(2).lower())
    return f"{n} {unit}{'' if n in ('1', '0.5') else 's'}"


# ------------------------------------------------------------------ fraud

METHODS = {
    ("phonepe", "phone pe"): "UPI · PhonePe", ("gpay", "google pay"): "UPI · Google Pay", ("paytm",): "UPI · Paytm",
    ("bhim",): "UPI · BHIM", ("upi",): "UPI", ("debit card", "credit card", "card"): "Card",
    ("net banking", "netbanking"): "Net banking", ("neft", "imps", "rtgs"): "Bank transfer",
}
BANKS = {
    ("sbi", "state bank"): "State Bank of India", ("pnb", "punjab national"): "Punjab National Bank",
    ("hdfc",): "HDFC Bank", ("icici",): "ICICI Bank", ("axis",): "Axis Bank", ("bank of baroda", "bob"): "Bank of Baroda",
    ("canara",): "Canara Bank", ("union bank",): "Union Bank of India", ("kotak",): "Kotak Mahindra Bank",
    ("indian bank",): "Indian Bank", ("bank of india",): "Bank of India", ("yes bank",): "Yes Bank",
    ("airtel payment",): "Airtel Payments Bank", ("india post", "ippb"): "India Post Payments Bank",
}


def find_method(utterance: str) -> str | None:
    t = utterance.lower()
    return next((v for k, v in METHODS.items() if any(w in t for w in k)), None)


def find_bank(utterance: str) -> str | None:
    t = f" {utterance.lower()} "
    return next((v for k, v in BANKS.items() if any(f" {w}" in t for w in k)), None)


_UNKNOWN = ["pata nahi", "pata nahin", "nahi pata", "nahin pata", "don't know", "dont know", "not sure", "yaad nahi", "malum nahi", "maloom nahi"]


def says_unknown(utterance: str) -> bool:
    t = utterance.lower()
    return any(w in t for w in _UNKNOWN)


# ------------------------------------------------------------------ rail

RAIL_CATEGORIES = [
    ("MEDICAL", "Medical emergency", True, ["doctor", "medical", "bimar", "unwell", "behosh", "chot", "heart"]),
    ("SECURITY", "Security problem", True, ["chori", "theft", "fight", "ladai", "security", "threat", "chura"]),
    ("WOMEN SAFETY", "Woman passenger unsafe", True, ["woman", "mahila", "ladki", "harass", "chhed"]),
    ("WATER", "No water", False, ["water", "paani", "pani"]),
    ("CLEANLINESS", "Coach or toilet not clean", False, ["dirty", "ganda", "safai", "clean", "kachra", "toilet"]),
    ("ELECTRICAL", "AC, fan or light not working", False, [" ac ", "fan", "light", "charging", "bijli", "pankha"]),
    ("LINEN", "Bedroll missing or dirty", False, ["bedroll", "chadar", "blanket", "linen", "takiya"]),
    ("CATERING", "Food or overcharging", False, ["food", "khana", "pantry", "mrp", "overcharg", "catering"]),
    ("STAFF", "Problem with staff", False, ["tte", "staff", "rude", "bribe", "rishwat", "paise maang"]),
    ("BERTH", "Someone on my berth", False, ["occupied", "kabza", "meri seat", "meri berth"]),
    ("LOST ITEM", "Item left behind", False, ["lost", "bhool", "chhoot", "left behind", "bag"]),
]


def rail_problem(utterance: str, coach: str | None = None) -> str | None:
    t = f" {utterance.lower()} "
    for _, summary, _, words in RAIL_CATEGORIES:
        if any(w in t for w in words):
            where = f" in coach {coach.split(' ·')[0]}" if coach else ""
            return summary + where
    cleaned = re.sub(r"(?i)\s*pnr[^.]*\.?", "", utterance).strip().rstrip(".")
    return cleaned[:80] or None
