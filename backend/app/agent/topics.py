"""One assistant (Sahayak), three tool sets. Slot keys match what the app's hand-off screens read."""

from __future__ import annotations

from dataclasses import dataclass, field


@dataclass(frozen=True)
class SlotDef:
    key: str
    label: str
    ask: dict[str, str]                # lang ("hi" | "en") → question
    required: bool = True
    strict: bool = False               # True: the value must be recognised (PNR, UTR); free text is not accepted
    confirm: bool = False              # read back digit by digit and ask "Sahi hai?"
    skippable: bool = False            # "pata nahi" is a valid answer
    type: str = "text"
    pattern: str | None = None


@dataclass(frozen=True)
class TopicDef:
    id: str
    title: str
    helpline: str
    greeting: dict[str, str]
    opening_tool: tuple[str, str]
    slots: list[SlotDef]
    done: dict[str, str]
    done_tool: tuple[str, str]
    follow_tools: list[tuple[str, str]] = field(default_factory=list)
    handoff_slot: tuple[str, str] | None = None


FRAUD = TopicDef(
    id="Fraud", title="Cyber fraud", helpline="1930",
    greeting={"hi": "Namaste! Batayiye, kya hua?", "en": "Hello! Tell me what happened."},
    opening_tool=("TOOL · CYBER FRAUD", "Started a cyber-fraud report"),
    slots=[
        SlotDef("amount", "Amount lost", {"hi": "Kitne paise gaye?", "en": "How much money was taken?"}, strict=True, type="amount"),
        SlotDef("when", "When", {"hi": "Yeh kab hua — aaj ya kal, kis samay?", "en": "When did it happen — today or yesterday, what time?"}),
        SlotDef("utr", "UTR / transaction ID", {"hi": "UTR number bataiye. Yeh 12 number ka hota hai, payment app ki history mein milega.",
                                                "en": "Please tell me the UTR number. It has 12 digits and is in your payment app's history."},
                strict=True, confirm=True, skippable=True, type="digits", pattern=r"^\d{10,22}$"),
        SlotDef("method", "Paid using", {"hi": "Paise kis app se gaye — PhonePe, Google Pay ya bank app?",
                                         "en": "Which app was used — PhonePe, Google Pay or a bank app?"}),
        SlotDef("bank", "Bank", {"hi": "Aapka khaata kis bank mein hai?", "en": "Which bank is your account with?"}),
        SlotDef("scammer", "Scammer", {"hi": "Jis number se call ya SMS aaya, woh bataiye. Link yaad ho toh woh bhi.",
                                       "en": "Which number called or texted you? Tell me the link too if you remember it."}, skippable=True),
        SlotDef("story", "What happened", {"hi": "Aakhri sawaal: ek line mein bataiye kya hua tha?", "en": "Last question: in one line, what happened?"}),
    ],
    done={"hi": "Ho gaya! Saari details mil gayi. Ek baar check kar lijiye, phir cybercrime.gov.in ka form bhar denge.",
          "en": "Done! I have everything. Please check it once, then we will fill the cybercrime.gov.in form."},
    done_tool=("TOOL · COMPLAINT", "Your complaint is ready. Tap to check"),
)

CROP = TopicDef(
    id="Crop", title="Crop claim", helpline="14447",
    greeting={"hi": "Namaste! Fasal ko kya nuksaan hua?", "en": "Hello! What happened to your crop?"},
    opening_tool=("TOOL · CROP CLAIM", "Started your 72-hour crop claim"),
    follow_tools=[("TOOL · REMINDER", "Setting reminders before the deadline")],
    slots=[
        SlotDef("crop", "Crop · calamity", {"hi": "Kaunsi fasal thi, aur nuksaan kis wajah se hua — ole, baarish, baadh ya keede?",
                                             "en": "Which crop, and what caused the damage — hail, rain, flood or pests?"}),
        SlotDef("when", "Date of loss", {"hi": "Nuksaan kis din hua?", "en": "On which day did the damage happen?"}),
        SlotDef("village", "Village", {"hi": "Aapka gaon aur zila kaunsa hai?", "en": "Which village and district?"}),
        SlotDef("area", "Area hit", {"hi": "Kitne acre mein nuksaan hua?", "en": "How many acres were damaged?"}),
        SlotDef("policy", "PMFBY policy", {"hi": "Fasal bima ki policy ya bank khaata number bataiye. Nahi pata toh 'pata nahi' boliye.",
                                           "en": "Tell me your crop insurance policy or bank account number, or say 'don't know'."}, skippable=True),
    ],
    done={"hi": "Shabaash! Claim ki details taiyaar hain. Ab khet ki 3 photo lijiye — poora khet, paas se fasal, aur nuksaan.",
          "en": "Great! The claim details are ready. Now take 3 photos — the whole field, a close-up, and the damage."},
    done_tool=("TOOL · CAMERA", "Take 3 photos of the field. Tap to open"),
    handoff_slot=("photos", "Photos"),
)

RAIL = TopicDef(
    id="Rail", title="Rail complaint", helpline="139",
    greeting={"hi": "Namaste! Train mein kya problem hai?", "en": "Hello! What is the problem on the train?"},
    opening_tool=("TOOL · RAIL 139", "Started a Rail Madad complaint"),
    slots=[
        SlotDef("problem", "Problem", {"hi": "Train mein kya dikkat hai?", "en": "What is the problem on the train?"}),
        SlotDef("pnr", "PNR", {"hi": "PNR number bataiye — ticket SMS mein 10 number hota hai.",
                               "en": "Please tell me the PNR — the 10-digit number in your ticket SMS."},
                strict=True, confirm=True, type="digits", pattern=r"^\d{10}$"),
        SlotDef("coach", "Coach · berth", {"hi": "Coach aur berth number?", "en": "Coach and berth number?"}),
        # Rail Madad finds the train from the PNR, so the train number is only kept if the user says it.
        SlotDef("train", "Train", {"hi": "Train number bataiye.", "en": "Tell me the train number."}, required=False, strict=True,
                type="digits", pattern=r"^\d{5}$"),
    ],
    done={"hi": "SMS taiyaar hai. Tap karke dekh lijiye aur bhejiye.", "en": "The SMS is ready. Tap to check it and send."},
    done_tool=("TOOL · SMS", "SMS to 139 is ready. Tap to send"),
)

TOPICS: dict[str, TopicDef] = {t.id: t for t in (FRAUD, CROP, RAIL)}

WHICH = {"hi": "Main madad karta hoon. Batayiye — paise ka fraud, fasal ka nuksaan, ya train ki problem?",
         "en": "I can help. Is it money lost to fraud, crop damage, or a problem on a train?"}

URGENT = {
    "Fraud": {"hi": "Paise abhi gaye hain? 1930 par turant call karne se paise rukne ka sabse achha mauka hai.",
              "en": "Calling 1930 in the first hours gives the best chance to stop the money."},
    "Crop": {"hi": "72 ghante ke andar bima company ko nuksaan batana zaroori hai.",
             "en": "72-hour window: tell the insurer about the damage soon."},
    "Rail": {"hi": "Koi ghayal ya khatre mein hai? Abhi 139 par call kijiye.",
             "en": "Is someone hurt or unsafe? Call 139 now."},
}

SAFETY = {"hi": "Ruk jaiye — OTP, PIN, CVV ya card number kabhi kisi ko mat batayiye, mujhe bhi nahi. Chaliye aage badhte hain.",
          "en": "Stop — never share an OTP, PIN, CVV or card number, not even with me. Let's continue."}

HANG_UP = {"hi": "Agar woh aadmi abhi bhi line par hai, turant phone kaat dijiye aur koi code mat batayiye.",
           "en": "If that person is still on the line, hang up now and don't share any code."}

RETRY = {"hi": "Maaf kijiye, samajh nahi aaya. ", "en": "Sorry, I didn't catch that. "}

READ_BACK = {"hi": "{label} {digits}. Sahi hai?", "en": "{label} {digits}. Is that right?"}


def lang_key(tag: str) -> str:
    return "en" if tag.lower().startswith("en") else "hi"
