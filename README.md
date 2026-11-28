# BoloSahayak — बोलो, मदद मिलेगी

**Report UPI fraud, crop damage or a train problem just by speaking — in Hindi, English or Hinglish.**

India has the right helplines (1930 for cyber fraud, 14447 for crop insurance, 139 for trains), but people panic, don't know which one to use, and get stuck on English forms. BoloSahayak is one voice agent: you tap once, say what happened in your own words, and it

1. works out which service you need,
2. pulls every detail out of what you said (even five things in one breath),
3. asks only for what's missing — one short question at a time,
4. reads the important numbers back to you digit by digit,
5. hands you a ready complaint: one-tap call to the helpline, the official portal, copy-ready form fields and a WhatsApp share.

The core flow is **ScamSOS** (money lost to UPI / bank fraud). **FasalClaim AI** (crop loss, 72-hour window) and **RailBolo** (train complaints, 139 emergencies) run on the same engine.

## Run it (one command)

```bash
docker compose up --build
```

Open **http://localhost:8080** in **Chrome** (desktop or Android) and tap the orb. Allow the microphone when asked.

No API keys are needed. Everything — understanding, the conversation, the complaint — runs without any key.

Without Docker: `node server.js` (Node 18+, no `npm install` needed).

## Try it

Tap the orb and say (or tap one of the sample lines):

> "Kal shaam 6 baje ek call aaya, bola bank se hai, maine OTP de diya aur SBI se 20,000 kat gaye"

BoloSahayak tells you to call 1930 first, notes ₹20,000 / yesterday 6 pm / SBI from that one sentence, then asks only for the payment mode, the UTR (you can read it out digit by digit or paste the bank SMS) and the fraudster's number. It reads everything back, you say "haan", and the complaint is ready.

Things worth trying:

- Say your OTP out loud ("mera OTP 482913 hai") — it stops you, hides the number and never stores it.
- Paste a bank SMS into the text box — amount, UTR, UPI ID and bank are filled in one go.
- During the read-back say "nahi, raqam galat hai" — it asks only for the amount again.
- Speak English — it switches language on its own (or use the हिं · EN toggle).
- Say "train mein ek yatri ki tabiyat kharab hai" — the 139 emergency button appears immediately.
- Say nothing, or something unclear, twice — it offers a keypad for just that one field.

## How it works

| Part | File | What it does |
|---|---|---|
| Understanding | `public/js/nlu.js` | Offline Hindi / English / Hinglish understanding: number words (बीस हज़ार, dhai lakh, 20k), digits read one by one, time phrases (कल शाम 6 बजे), banks, UPI apps, UTR / PNR / phone / UPI IDs, crop and train details, the OTP / card-number guard, and the router. |
| Agents | `public/js/agents.js` | Each agent is plain config: the details it needs, how it asks, how it reads back, the final complaint. Add a fourth agent here. |
| Conversation | `public/js/dialog.js` | Slot filling, read-back and corrections, either-or questions when speech recognition is unsure ("2,000 kahe ya 20,000?"), keypad fallback after two failed tries, emergencies and deadlines. Pure logic — tested in Node. |
| Voice | `public/js/voice.js` | Browser speech recognition and speech synthesis. Keeps listening through short pauses and ends the turn after ~1.3 s of silence; tap the orb to interrupt the agent. |
| Screen | `public/js/app.js`, `index.html`, `css/styles.css` | Orb, live transcript, case card that fills in as you talk, urgent call bar, "complaint ready" sheet. |
| Server | `server.js` | Serves the app. Optional `/api/understand` uses Gemini **only** when the offline rules can't understand a reply. |

### Optional: Gemini fallback

```bash
GEMINI_API_KEY=your_key docker compose up --build
```

Without the key the app shows "Offline mode (no AI key)" and works fully. With it, replies the rules don't understand are sent to Gemini (OTP-like numbers are removed first). Set `GEMINI_MODEL` to change the model.

## Tests

```bash
npm test
```

26 tests cover the hard cases: long Hinglish sentences, Devanagari number words, digit-by-digit UTRs, bank SMS parsing, the OTP guard, corrections, either-or questions, keypad fallback, language switching, the 139 emergency and the 72-hour crop window. The Docker build runs them too.

## Privacy and safety

- Never asks for, and actively blocks, OTP / PIN / CVV / passwords / card numbers.
- Nothing is submitted to any government system — the app prepares the complaint, the person makes the call or files it themselves.
- No database; nothing is stored on the server. Speech recognition is done by the browser (Chrome sends audio to its speech service).

## Limits of this prototype

- Voice input needs Chrome (or another browser with the Web Speech API) and an internet connection; other browsers fall back to typing.
- The microphone only works on `https://` or `localhost`. To test on a phone, use a deployed HTTPS link or a tunnel.
- Hindi and English first; more Indian languages are the next step (e.g. Bhashini or Sarvam speech models).
