<div align="center">

<img src="docs/banner.jpg" alt="BoloSahayak — speak your problem, the right official help starts" width="100%">

### Report UPI fraud, crop damage or a train problem just by speaking — in Hindi, English or Hinglish.

[**▶ Watch the 2-min demo**](https://youtu.be/XKOiM6U7K3U) &nbsp;·&nbsp; [**Run it**](#-run-it-in-one-command) &nbsp;·&nbsp; [**How it works**](#-how-it-works) &nbsp;·&nbsp; [**Screens**](#-screens)

![Voice-first](https://img.shields.io/badge/voice--first-Hindi%20·%20English%20·%20Hinglish-f5a524?style=flat-square)
![No API keys](https://img.shields.io/badge/API%20keys-not%20needed-34d399?style=flat-square)
![Tests](https://img.shields.io/badge/tests-26%20passing-34d399?style=flat-square)
![Docker](https://img.shields.io/badge/docker%20compose-up-2496ED?style=flat-square&logo=docker&logoColor=white)
![Node](https://img.shields.io/badge/node-18%2B-339933?style=flat-square&logo=node.js&logoColor=white)
![Dependencies](https://img.shields.io/badge/npm%20dependencies-0-e2603c?style=flat-square)

</div>

---

## ▶ Demo

<div align="center">
<a href="https://youtu.be/XKOiM6U7K3U"><img src="docs/demo-thumb.jpg" alt="Watch the BoloSahayak demo on YouTube" width="80%"></a>
</div>

## 🧩 The problem

India already has the right help. People just can't reach it in time.

| 24 lakh | 72 hours | 6.94 lakh |
|:--:|:--:|:--:|
| financial fraud complaints in 2025 (₹22,495 crore reported) | is all a farmer has to report local crop damage for insurance | RailMadad assistance cases in 2025-26 |
| Help: **1930** · cybercrime.gov.in | Help: **14447** · Crop Insurance app | Help: **139** · RailMadad |

In a panic, people don't know which number or portal to use, the forms are long and mostly in English, and the minutes that matter slip away.

<sub>Sources: Ministry of Home Affairs reply in Rajya Sabha (NCRP data, 2025) · PMFBY guidelines on loss intimation · Ministry of Railways reply in Lok Sabha (Jul 2026).</sub>

## 💡 What BoloSahayak does

You tap once and say what happened, in your own words. BoloSahayak works out which help you need, pulls every detail out of what you said, asks only for what's missing, reads the important numbers back, and hands you a ready complaint.

| Agent | For | Asks for | Hands you off to |
|---|---|---|---|
| 🛡️ **ScamSOS** *(core flow)* | Money lost to UPI / bank fraud | amount, time, bank, payment mode, UTR, fraudster's number / UPI ID | **1930** first, then cybercrime.gov.in |
| 🌾 **FasalClaim AI** | Crop damage | crop, cause, date, village, damaged area, khasra, name | **14447** / Crop Insurance app, with a 72-hour countdown |
| 🚆 **RailBolo** | A problem on a train | problem type, PNR, coach, berth | RailMadad; medical or safety → **139** immediately |

## 🎬 See it work

<table>
<tr>
<td width="34%" align="center"><img src="docs/flow.gif" alt="BoloSahayak ScamSOS flow, from one sentence to a ready complaint" width="290"></td>
<td>

**1. Say it once, in one breath**
> *“10 minute pehle ek call aaya, bola bank se hai, maine OTP de diya aur SBI se 20,000 kat gaye”*

It says **“call 1930 now”** first (with a one-tap call bar), then picks **₹20,000 · 10 minutes ago · SBI** out of that one sentence.

**2. Asks only what's missing**: payment mode, then the UTR.

**3. Blocks OTPs**: say *“mera OTP 482913 hai”* and it stops you, hides the number and never stores it.

**4. Numbers, digit by digit**: read the UTR out one digit at a time, or paste the bank SMS. Say *“pata nahi”* to skip what you don't know.

**5. Reads everything back**: *“₹20,000, 10 minutes ago, SBI, UPI, UTR 4 5 2, 1 8 7, 3 9 6, 0 1 2 — sahi hai?”*

**6. Complaint ready**: one-tap call to 1930, the official portal, every field ready to paste, WhatsApp share.

</td>
</tr>
</table>

## 📱 Screens

<table>
<tr>
<td align="center" width="25%"><img src="docs/screens/01-speak-once.jpg" alt="Speak once: 1930 call bar and details picked from one sentence"><br><sub><b>Speak once</b><br>1930 first, 3 details from 1 sentence</sub></td>
<td align="center" width="25%"><img src="docs/screens/02-otp-blocked.jpg" alt="OTP blocked and hidden"><br><sub><b>OTP blocked</b><br>hidden, never stored</sub></td>
<td align="center" width="25%"><img src="docs/screens/03-read-back.jpg" alt="Read-back before confirming"><br><sub><b>Read-back</b><br>nothing misheard</sub></td>
<td align="center" width="25%"><img src="docs/screens/04-complaint-ready.jpg" alt="Complaint ready sheet"><br><sub><b>Complaint ready</b><br>call · portal · copy · WhatsApp</sub></td>
</tr>
<tr>
<td align="center"><img src="docs/screens/05-form-fields.jpg" alt="Details ready to paste into the official form"><br><sub><b>Ready-to-paste fields</b><br>for the official form</sub></td>
<td align="center"><img src="docs/screens/06-fasalclaim-72h.jpg" alt="FasalClaim AI with the 72-hour countdown"><br><sub><b>FasalClaim AI</b><br>72-hour window counts down</sub></td>
<td align="center"><img src="docs/screens/07-railbolo-139.jpg" alt="RailBolo medical emergency goes to 139"><br><sub><b>RailBolo</b><br>emergency → 139 now</sub></td>
<td align="center"><img src="docs/screens/00-home.jpg" alt="Home screen with the voice orb"><br><sub><b>Home</b><br>one orb, tap and speak</sub></td>
</tr>
</table>

## 🗣️ Built for real, messy speech

| Real-world speech | How BoloSahayak handles it |
|---|---|
| **Mixed languages** | Hindi (Devanagari), English and Hinglish; switches reply language on its own |
| **Numbers said any way** | *“bees hazaar”*, *“dhai lakh”*, *“20k”*, digits one by one, *“double 7”* |
| **Doesn't cut you off** | Keeps listening through pauses; ends the turn after ~1.3 s of silence; tap the orb to interrupt |
| **Never guesses key numbers** | Reads them back; asks *“2,000 ya 20,000?”* when unsure; keypad after two failed tries |
| **Safe by design** | Blocks OTP, PIN, CVV and card numbers; never promises money back; nothing is submitted for you |
| **Paste the bank SMS** | Amount, UTR, UPI ID and bank are filled in one go |
| **Works without keys** | Its own offline understanding runs in the browser; Gemini is an optional fallback |

## 🚀 Run it in one command

```bash
docker compose up --build
```

Open **http://localhost:8080** in **Chrome** (desktop or Android), tap the orb and allow the microphone.

No API keys are needed — everything (understanding, conversation, complaint) works without any key.

<details>
<summary>Without Docker · optional Gemini fallback</summary>

```bash
node server.js            # Node 18+, no npm install needed
npm test                  # 26 tests
```

```bash
GEMINI_API_KEY=your_key docker compose up --build
```

Without the key the app shows *“Offline mode (no AI key)”* and works fully. With it, replies the offline rules can't understand are sent to Gemini (OTP-like numbers are removed first). Set `GEMINI_MODEL` to change the model.

</details>

**Try saying:**
- *“Kal shaam 6 baje ek call aaya, bola bank se hai, maine OTP de diya aur SBI se 20,000 kat gaye”*
- *“कल ओले पड़े, मेरी गेहूं की फ़सल खराब हो गई, तीन बीघा में नुकसान है”*
- *“Train mein mere saath wale yatri ki tabiyat bahut kharab hai”*
- *“I lost 5000 rupees on Google Pay this morning after clicking a link”*

## 🔧 How it works

```mermaid
flowchart LR
    A["🎙️ You speak<br/>Hindi · English · Hinglish"] --> B["voice.js<br/>browser speech-to-text"]
    B --> C["nlu.js<br/>offline understanding"]
    C --> D["dialog.js<br/>ask only what's missing<br/>read-back · either-or"]
    D --> E["agents.js<br/>ScamSOS · FasalClaim AI · RailBolo"]
    E --> F["✅ Complaint ready<br/>call · portal · copy · WhatsApp"]
    D --> G["🔊 Speaks back"]
    C -. "optional" .-> H[("server.js<br/>Gemini fallback")]
```

| Part | File | What it does |
|---|---|---|
| Understanding | [`public/js/nlu.js`](public/js/nlu.js) | Number words (बीस हज़ार, dhai lakh, 20k), digits read one by one, time phrases (कल शाम 6 बजे), banks, UPI apps, UTR / PNR / phone / UPI IDs, crop and train details, the OTP / card-number guard, and the router |
| Agents | [`public/js/agents.js`](public/js/agents.js) | Each agent is plain config: details needed, how it asks, how it reads back, the final complaint. Add a fourth agent here |
| Conversation | [`public/js/dialog.js`](public/js/dialog.js) | Slot filling, read-back and corrections, either-or questions, keypad fallback, emergencies and deadlines. Pure logic, tested in Node |
| Voice | [`public/js/voice.js`](public/js/voice.js) | Browser speech recognition and synthesis; listens through short pauses; tap to interrupt |
| Screen | [`public/js/app.js`](public/js/app.js) | Orb, live transcript, case card that fills in as you talk, urgent call bar, “complaint ready” sheet |
| Server | [`server.js`](server.js) | Serves the app with zero npm dependencies; optional `/api/understand` Gemini fallback |

## ✅ Tests

```bash
npm test
```

26 tests cover the hard cases: long Hinglish sentences, Devanagari number words, digit-by-digit UTRs, bank SMS parsing, the OTP guard, corrections, either-or questions, keypad fallback, language switching, the 139 emergency and the 72-hour crop window. The Docker build runs them too.

## 🔒 Privacy and safety

- Never asks for — and actively blocks — OTP, PIN, CVV, passwords and card numbers.
- Nothing is submitted to any government system. BoloSahayak prepares the complaint; you make the call or file it.
- No database and nothing stored on the server. Speech recognition is done by the browser.

## 🗺️ Limits and what's next

- Voice input needs Chrome (or another browser with the Web Speech API) and internet; other browsers fall back to typing.
- The microphone works only on `https://` or `localhost`.
- Next: real-user testing, more Indian languages (Bhashini / Sarvam speech models), and direct-filing partnerships.

---

<div align="center">

**Team JeRad** — Jiyad Hussain · RD Shubham<br>
Built for **Build for Bharat 2026** · Theme: Public infrastructure and civic services

<sub>बोलो, मदद मिलेगी</sub>

</div>
