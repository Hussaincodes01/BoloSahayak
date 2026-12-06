# BoloSahayak backend: system design

## 1. Requirements

**What it does**
- One voice helper, Sahayak, for three jobs: money lost to online fraud (1930), crop damage claims (14447, 72-hour window) and train problems (Rail Madad 139).
- It listens, works out which job this is, fills a form slot by slot, reads numbers back, then hands over one "needs you" action: submit the complaint, take the photos, or send the 139 SMS. **It never submits anything by itself.**
- Cases are saved on the phone first and synced to the server; there is an optional login (phone OTP or Google), and "Delete my data" works from the app and from a web page.

**Non-functional**

| Need | Target |
|---|---|
| Users at launch | 1–10k installs; about 50 conversations an hour at peak |
| Reply latency (text socket) | under 300 ms with the rules engine; under 4 s when Gemini helps |
| Cost | ₹0 a month at launch (free tiers), capped spending after that |
| Privacy | OTP, PIN, CVV and card numbers never stored or logged; case details encrypted; no raw transcripts on the server |
| Networks | Works on patchy 3G/4G: the socket reconnects and the conversation resumes |

**Constraints**: a student team, a Play Store launch, Indian users (Hindi, Hinglish, English), and the existing Android contract (`docs/API_SETUP.md`) must not change.

## 2. High-level design

```
 Android app ──HTTPS──►  Cloud Run (asia-south1, Mumbai)  ──►  Firestore (cases, otp, tokens, users, reports)
   │  on-device: speech→text,         FastAPI: REST /v1 + WS /v1/voice     every case encrypted (AES-256-GCM)
   │  secret guard, PDF, reminders    ├─ dialog engine (rules first)  ──►  Gemini Flash (optional: fills slots the
   │                                  ├─ auth: OTP / Google / install id      rules missed; 4 s timeout, then skipped)
   └──WSS /v1/voice?session=…  ──────►├─ SMS sender (Twilio or your DLT webhook)
                                      └─ live-token minting  ──►  Gemini Live (optional: phone talks to it directly
                                                                   with a single-use, 1-minute token)
 Secret Manager: field key, Gemini key, SMS secrets     Cloud Logging: JSON lines, no request bodies
```

**Why one service.** At this size a single container is cheaper and easier to run than several. The parts are separate Python modules (`agent/`, `store/`, `routes/`, `integrations.py`) so the dialog engine can move to its own service later without changing the app.

**Data flow for one turn**
1. The phone turns speech into text and checks it for secrets (the first guard). A secret never leaves the phone.
2. `user_text` goes over the socket. The server checks for secrets again (the second guard).
3. The engine routes the topic (first turn only), runs the rules extractor, then Gemini for anything still missing.
4. It sends `slot` events for what it found, reads back a PNR or UTR digit by digit, and asks for the next missing slot.
5. When everything is filled it sends a `needs_you` tool card and `complete`. The app saves the case and syncs it.

## 3. Deep dive

### Data model (Firestore)

| Collection | Key | Fields | Lifetime |
|---|---|---|---|
| `cases` | `BS-123456` | agent, lang, status, `slots_enc` (encrypted JSON), deadline_at, created_at, updated_at, install_id, user_id | until the user deletes it |
| `otp` | random request id | phone lookup (HMAC), phone_enc, code_hash (SHA-256 of id+code), attempts, `expires` | 5 min (TTL policy) |
| `tokens` | SHA-256 of the token | user_id, `expires` | 90 days (TTL policy) |
| `users` | `u_<hmac>` / `g_<hmac>` | profile_enc (name, phone, state, district), language | until deleted |
| `reports` | auto id | scrubbed answer text, reason, comment | kept for safety review |

The database never holds a raw phone number, token or OTP. A full database leak gives encrypted blobs and hashes; the key lives in Secret Manager.

### API
The app contract is unchanged; additions are `DELETE /v1/cases/{id}`, `GET /v1/me` and the `session` parameter on the socket. Every request carries `X-Install-Id`, plus `Authorization: Bearer` when signed in and `X-Firebase-AppCheck` when App Check is on. A case answers **404 to anyone who did not create it**, the same as a missing case, so ids cannot be probed.

### Dialog engine
- **Rules first, model second.** Amounts, PNR, UTR, coach and berth, dates, crops, banks and payment apps come from deterministic parsers. They are fast, free and never make up a number. Gemini only fills what is still empty, and its answers go through the same validators.
- **Templated replies.** The assistant's sentences come from fixed Hindi and English templates, so the model never speaks unchecked text to the user. That matters for the Play Store AI-content policy, and it is why `/report` exists.
- **Read-back.** A PNR or UTR is repeated digit by digit. "Haan" confirms; "nahi" clears it and asks again; a new number replaces it; anything else counts as a yes and is treated as the next answer, so the conversation never gets stuck.
- **Resume.** Conversations stay in memory for 30 minutes, keyed by `session` plus owner. Cloud Run session affinity sends a reconnect back to the same instance.

### Errors and retries
- App → server: OkHttp retries the socket with backoff (1, 2, 4, 8, 16 s); anything typed while offline is queued and sent in order.
- Case upload fails → the case stays `remoteId = null` (or `updatePending = true`) and is sent when the phone is online again.
- Gemini slow or down → 4 s timeout; the rules answer stands.
- SMS provider down → 502 with a plain message; the app shows "try again".

## 4. Scale and reliability

**Load estimate.** 10k installs × 2 conversations a month × 12 turns ≈ 240k socket messages a month, plus about 100k REST calls. Firestore: about 3 writes and 3 reads per case, so roughly 60k writes a month, far under 20k a day.

**Cloud Run sizing.** 1 vCPU, 512 MiB, concurrency 80, min 0, max 3 instances. An idle socket bills while it is open, so the server closes sockets after 10 idle minutes.

**What breaks first and the fix**

| Growth | Bottleneck | Next step |
|---|---|---|
| Over 3 instances | The in-memory rate limiter and session registry are per instance | Move both to Memorystore (Redis), or keep session affinity and accept a fresh start on a rare cross-instance reconnect |
| Over 1M messages a month | Idle-socket billing | Request-based billing plus shorter idle timeout, or move voice fully to Gemini Live on the phone |
| Real money flowing | Abuse of the OTP SMS | Enforce App Check (`BS_APP_CHECK=enforce`), add reCAPTCHA on the web page, and add a daily SMS budget |

**Monitoring.** Cloud Run's built-in metrics (5xx rate, latency, instance count), a log-based metric on `severity=ERROR`, and a **billing budget alert at ₹500** so a mistake can't run up a bill.

## 5. Trade-offs

| Decision | Chose | Gave up | Revisit when |
|---|---|---|---|
| Cloud | Google Cloud (Cloud Run + Firestore) | AWS Lambda + DynamoDB | Never for cost; only if a sponsor gives AWS credits |
| Database | Firestore | Postgres (Cloud SQL has no free tier) | When you need reporting across cases: export to BigQuery |
| Extraction | Rules + optional Gemini | An LLM for everything (more natural, but costlier, slower, and can make up numbers) | When the "Report this answer" rate on rules is high |
| Sessions | In memory + affinity | Redis (≈$15+ a month) | More than 3 instances |
| Login | Optional; install id by default | Mandatory accounts | When cases need to move between phones |
| Encryption | App-level AES-GCM per field | Cloud KMS CMEK (costs money and has a 0 quota for CMEK Firestore by default) | Enterprise or government partners ask for it |

## 6. Version 2 additions

### One agent, one router
Every turn goes through `agent/router.py`: Fraud (1930), Crop (14447), Rail (139), Emergency (112), Women (181).
Rules decide first; Gemini is asked only when rules can't tell, and may only answer one of those names. The router
can move a conversation mid-chat ("aur train mein mera phone bhi chori ho gaya") and keeps the earlier details parked.

### One tap from the complaint: the template library
`agent/templates/templates.json` is shared by the server and the app. When a case is complete the agent picks the
templates that fit the facts (UPI vs card vs net-banking letter, 139 SMS, cybercrime field sheet, PMFBY letter, call
scripts) and sends each as a `draft` event. The app shows a card whose single button dials, opens the SMS or mail app
with everything filled, or opens the official portal with every field ready to copy. The voice model can also ask for a
specific one (`find_template`).

### Natural voice
```
phone mic 16 kHz ──► /v1/live (Cloud Run) ──► Gemini Live native audio (affective dialog)
phone speaker   ◄── 24 kHz voice + events ◄──   tools run in our engine, transcripts checked by the guard
```
Without a Gemini key, or if the live socket fails, the app falls back to the text socket and on-device TTS, which is
paced like speech: "…" becomes a pause, sentences vary slightly in speed and pitch, a soft generated sigh comes before
sympathetic lines, and a light "Hmm…" opens some questions.

### Glass bubble
`GlassBubble.kt`: an AGSL shader on Android 13+ (refraction, Fresnel rim, specular glints, caustics, a wobbling
surface) driven by the assistant's voice level (real PCM loudness in natural voice, word-by-word pulses with TTS) and
the microphone level. Android 8–12 get a Canvas version with the same motion.

### Guardrails and post-quantum crypto
See `SECURITY_REVIEW.md` for the full list and test evidence.

### Cost and latency: the cheapest path that works

Every turn takes the cheapest step that can answer it, and only hard conversations reach the live voice model.

```
user turn ─▶ guard ─▶ rules (free, ~1 ms) ──answered──▶ reply
                         │ missed what this turn is about
                         ▼
                 answer cache (memory, 30 min; routing by sentence shape) ──hit──▶ reply
                         │ miss
                         ▼
                 small model: Flash-Lite, minimal thinking, ≤200 tokens, 3 s timeout ──▶ reply
                         │ conversation is hard (confused, upset, stuck twice, several problems)
                         ▼
                 `escalate` ─▶ app reconnects to /v1/live with the same session id
                              ─▶ Gemini 3.1 Flash Live (BS_GEMINI_LIVE_MODEL_COMPLEX) + handover note
```

* **Voice:** the app asks for audio one sentence at a time (`SpeechChunks.kt` and `voice_tts.sentences` split
  the same way) and plays sentence one while the next is made. Fixed sentences (questions, greetings) are made
  once at start-up and kept on disk (`data/tts-cache`); anything that could hold user data stays in memory only.
* **Live mode** (`BS_LIVE_MODE`): `escalate` (default), `always` (live voice from the start), `off`.
* **Counters:** `GET /v1/stats` (dev only) shows rules-only turns, cache hits, model calls and escalations.
* **Prompt order:** the fixed system instruction comes first, so Gemini's automatic (implicit) prompt cache
  can apply when a prompt is long enough.

## 7. What changed in the app (bugs fixed)

See the list in the README's "Backend and fixes" section; every fix has a test in `backend/tests` or `app/src/test`.
