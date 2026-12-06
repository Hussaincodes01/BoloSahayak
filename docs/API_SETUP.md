# Setting up the API — where and how

The app ships in **demo mode**: a built-in fake backend answers everything, so it runs with no server.
Connecting a real backend means changing **one file**, `local.properties`, and rebuilding. No screen code changes.

---

## 1. Open the project

1. Unzip the folder.
2. Install **Android Studio** (it includes the JDK and the Android SDK).
3. In Android Studio choose **File → Open** and pick the `BoloSahayak` folder (the one with `settings.gradle.kts`).
4. Wait for "Gradle sync" to finish. Android Studio creates `local.properties` with your SDK path.
5. Connect your phone (USB debugging on) or start an emulator, then press **Run ▶**.
   The app opens in demo mode.

## 2. Where to set the API: `local.properties`

`local.properties` sits in the project root, next to `settings.gradle.kts`. It is not committed to git, so
each developer or machine keeps its own server address. Add these lines below the `sdk.dir=` line:

```properties
# Your backend. Must end with /v1/
bs.apiBaseUrl=https://api.yourdomain.in/v1/
# false = use the real backend, true = demo mode (default)
bs.useFakeBackend=false

# Optional: pages linked from Profile › Privacy and Delete my data (Play Store policy)
bs.privacyUrl=https://yourdomain.in/privacy
bs.termsUrl=https://yourdomain.in/terms
bs.grievanceEmail=grievance@yourdomain.in
```

Then rebuild: press **Run ▶** again, or run `./gradlew :app:installDebug` with the phone connected.
These values are compiled into `BuildConfig` (see the top of `app/build.gradle.kts`). After any change to
`local.properties`, rebuild the app.

> You can also pass them on the command line, e.g. `./gradlew :app:assembleRelease -Pbs.apiBaseUrl=https://… -Pbs.useFakeBackend=false`.
> The defaults themselves live in `app/build.gradle.kts` in the `setting("bs…", default)` calls.

### Which address to use

| Where your server runs | `bs.apiBaseUrl` | Build to use |
|---|---|---|
| Deployed with HTTPS (Cloud Run, VPS, …) | `https://api.yourdomain.in/v1/` | Debug or release |
| On your computer, app in the **emulator** | `http://10.0.2.2:8080/v1/` (10.0.2.2 = your computer) | Debug |
| On your computer, app on a **phone on the same Wi-Fi** | `http://192.168.1.23:8080/v1/` (your computer's LAN IP) | Debug |
| On your computer, reached through a tunnel (cloudflared, ngrok) | `https://<random>.trycloudflare.com/v1/` | Debug or release |

Plain `http://` only works in **debug** builds; `app/src/debug/res/xml/network_security_config.xml` allows it.
Release builds accept **HTTPS only**, as Android requires.

To find your computer's LAN IP, run `ipconfig` on Windows or `ifconfig` / `ip addr` on macOS and Linux.
Allow port 8080 in your firewall.

## 3. Try it right now with the real backend

`backend/` is the production server (FastAPI). Locally it runs fully in memory with no keys at all;
on Google Cloud it uses Firestore, encrypts every case and sends real SMS codes (see `backend/README.md`).
`backend-mock/` is the older, simpler mock and is kept only for reference.

```bash
cd backend
pip install -r requirements.txt
uvicorn app.main:app --host 0.0.0.0 --port 8080
```

1. In `local.properties` set `bs.apiBaseUrl=http://10.0.2.2:8080/v1/` (emulator) or your LAN IP (phone), plus `bs.useFakeBackend=false`.
2. Run the app (debug).
3. Log in with any mobile number. The OTP is **123456**; the server also prints it.
4. Open a chat. The questions now come from the server.
5. Open `http://localhost:8080/` in a browser to see how many cases and reports the server has received.

## 4. Check any backend against the app's contract

This test runs the app's own Retrofit and WebSocket code against a server. It checks config, cases,
document, report, live-token, a full rail chat over `/v1/voice`, and that an OTP never leaves the phone.

```bash
BS_API_URL=http://127.0.0.1:8080/v1/ ./gradlew :app:testDebugUnitTest --tests '*BackendContractTest*'
```

On Windows PowerShell: `$env:BS_API_URL="http://127.0.0.1:8080/v1/"; ./gradlew.bat :app:testDebugUnitTest --tests '*BackendContractTest*'`.
Without `BS_API_URL` the test is skipped.

---

## 5. API reference

Base URL = `bs.apiBaseUrl`. All bodies are JSON. Unknown fields are ignored, so you can add fields freely.

**Headers on every request** (added in `data/remote/Network.kt`):

| Header | Value |
|---|---|
| `X-Install-Id` | Anonymous UUID per install (v1 needs no login) |
| `Authorization` | `Bearer <token>`, only after an optional OTP or Google sign-in |
| `X-Firebase-AppCheck` | App Check token, once you plug it into `TokenHolder.appCheck` |
| `Accept-Language` | `hi-IN, en-IN` |

### Cases (saved on the phone first, then synced)

`POST /v1/cases` → `{"id": "BS-24215"}`. The id you return becomes the case number the user sees.
```json
{
  "agent": "Fraud",                      // Fraud | Crop | Rail
  "lang": "hi-IN",
  "status": "Filed",                     // Draft | ActionNeeded | Filed | InProgress | Resolved
  "slots": {"amount": "₹5,000", "when": "Yesterday, night", "utr": "4128  9033  1172"},
  "deadline_at": 1765200000000,          // ms since epoch, crop 72-hour deadline, or null
  "created_at": 1765000000000,
  "device_install_id": "3f0c…"
}
```
- `PATCH /v1/cases/{id}` takes the same body and returns `{"id": "…"}`.
- `GET /v1/cases/{id}` returns the same body.
- `DELETE /v1/cases/{id}` → 204. The app calls it when the user deletes a case.
- A case can only be read, changed or deleted with the same `X-Install-Id` (or account) that created it;
  anyone else gets 404.
- `POST /v1/cases/{id}/document` takes `{"langs": ["hi","en"]}` and returns `{"text": "…", "pdf_url": null}`.
  The app already makes the PDF on the phone, so this endpoint is optional.

### Config and helplines

`GET /v1/config?lang=hi`
```json
{
  "version": "2026-12-01",
  "helplines": [{"number": "1930", "name": "Cyber fraud helpline", "description": "…", "category": "Money", "hours": "24 × 7"}],
  "links": {"cybercrime": "https://cybercrime.gov.in"},
  "agents": []
}
```
`category` is one of `Emergency | Money | Farm | Travel | Women`. If the call fails, the app uses its built-in list.

### Report this answer

`POST /v1/report` → 204
```json
{"text": "answer with personal data removed", "reason": "unsafe_advice", "comment": "", "model_version": "1.0.0"}
```
`reason` is one of `unsafe_advice | wrong_number | offensive | asked_private | other`.

### Optional sign-in (screens 01–02)

| Request | Body | Response |
|---|---|---|
| `POST /v1/auth/otp` | `{"phone": "+919876543210"}` | `{"request_id": "…", "resend_after": 30}` |
| `POST /v1/auth/otp/verify` | `{"request_id": "…", "code": "123456"}` | `{"token": "…", "user": {…}}` |
| `POST /v1/auth/google` | `{"id_token": "…"}` | `{"token": "…", "user": {…}}` |
| `POST /v1/auth/logout` | – | 204 |
| `GET /v1/me` | – | `user` (the app refreshes the profile with this after launch) |
| `POST /v1/me` | `{"name": "…", "phone": "…", "state": "…", "district": "…"}` | `user` (the phone number only changes through a new OTP) |
| `POST /v1/me/delete` | `{"reason": null}` | 204 (delete everything for this token / install id) |

A `user` object looks like this:
```json
{"id": "u1", "name": "Ramesh", "phone": "+919876543210", "language": "Hindi", "state": "UP", "district": "Barabanki", "guest": false}
```

### Live token (for a direct Gemini Live connection)

`POST /v1/live-token` takes `{"lang": "hi-IN", "agent": "Fraud"}`.
It returns `{"token": "…", "model": "…", "expires_at": 1765000060000, "ws_url": null}`.
The endpoint is already in `ApiService`. Call it from the Connecting screen when you add the Gemini Live client;
the current chat uses `/v1/voice` below.

---

## 6. The conversation socket: `WS /v1/voice?agent=Fraud&lang=hi-IN&session=<uuid>`

`agent` is `Fraud | Crop | Rail | General`. With `https://` in the base URL the app connects with `wss://`.
`session` is a random id the app keeps for one conversation. When mobile data drops, the app reconnects
with the same id and the server replays the filled details instead of starting over (for 30 minutes).
Each message is one JSON object.

**App → server**
```json
{"type": "user_text", "text": "Kal raat PhonePe se 5000 rupaye kat gaye"}
{"type": "edit_slot", "key": "amount", "value": "₹6,000"}
```
- `user_text` is what the user said (speech already turned into text on the phone) or typed.
- `edit_slot` is sent when the user corrects a field by tapping it.

**Server → app**

| `type` | Fields | What the app does |
|---|---|---|
| `agent` | `text` | Shows Sahayak's reply and reads it aloud |
| `typing` | – | Shows the "…" bubble |
| `tool` | `id`, `tool`, `action`, `state` (`running`/`done`/`needs_you`) | Tool card; send the same `id` again to update it. `needs_you` makes it tappable and opens the hand-off screen (complaint review, photos, 139 SMS). |
| `slot` | `key`, `label`, `value`, `state` (`pending`/`active`/`filled`) | "Details so far" list. Active = being asked now. |
| `urgent` | `text` | Red banner at the top (e.g. "Call 1930 now"). For rail it also opens the 139 emergency sheet. |
| `safety_stop` | – | Stops listening, buzzes, shows the safety notice |
| `complete` | – | Shows the final button: Check your complaint / Add photos and finish / Review the 139 SMS |

Here is an example exchange. Each step's server messages follow the user's turn, in order:

1. The server greets the user when the socket opens:
   - `{"type":"agent","text":"Namaste! Train mein kya problem hai?"}`
2. The user sends `{"type":"user_text","text":"Coach B2 mein paani nahi hai"}`. The server answers:
   - `{"type":"typing"}`
   - `{"type":"tool","id":"t1","tool":"TOOL · RAIL 139","action":"Started a Rail Madad complaint","state":"done"}`
   - `{"type":"slot","key":"problem","label":"Problem","value":"No water in coach B2","state":"filled"}`
   - `{"type":"slot","key":"pnr","label":"PNR","value":"Listening…","state":"active"}`
   - `{"type":"agent","text":"PNR number bataiye — 10 number."}`
3. Once all slots are filled, the server ends with:
   - `{"type":"tool","id":"t9","tool":"TOOL · SMS","action":"SMS to 139 is ready. Tap to send","state":"needs_you"}`
   - `{"type":"agent","text":"SMS taiyaar hai. Tap karke dekh lijiye aur bhejiye."}`
   - `{"type":"complete"}`

**Slot keys the hand-off screens read.** Use these keys so the complaint, SMS and PDF screens fill in:

| Agent | Slot keys |
|---|---|
| Fraud | `amount`, `when`, `utr`, `method`, `bank`, `scammer`, `story` |
| Crop | `crop`, `when`, `village`, `area`, `policy`, `photos` |
| Rail | `problem`, `pnr`, `train`, `coach` |

For crop, send `photos` as `active` at the end. The app fills it with `edit_slot` once the user adds the photos.

**Handled on the phone, not by the server:**
- OTP, PIN, CVV and card numbers are caught before sending (`RuleNlu.containsSecret`) and never leave the phone.
- Calls, SMS and links always open behind a confirmation card. Links open only for `.gov.in` and `.nic.in` addresses.
- Cases are saved on the phone first and work offline; syncing retries when the internet is back.

---

## 7. Where things live (if you need to change more than the URL)

| What | File |
|---|---|
| Server address, demo switch, policy links | `local.properties` → read in `app/build.gradle.kts` |
| Endpoints (Retrofit) | `app/src/main/java/com/bolosahayak/app/data/remote/ApiService.kt` |
| JSON shapes | `…/data/remote/Dtos.kt` |
| Headers, timeouts, logging, App Check | `…/data/remote/Network.kt` |
| Real implementations (auth, cases sync, helplines, report, `/v1/voice`) | `…/data/remote/RemoteRepositories.kt` |
| Fake implementations (demo mode) | `…/data/fake/` |
| Which one is used | `…/di/ServiceLocator.kt` (`BuildConfig.USE_FAKE_BACKEND`) |
| Interfaces the screens use | `…/data/repository/Repositories.kt` |
| Allowing `http://` in debug | `app/src/debug/res/xml/network_security_config.xml` |

**Still to do before going live:**
- **Google sign-in.** Add Credential Manager (`androidx.credentials` + `googleid`) in `RemoteAuthRepository.signInWithGoogle` and send the ID token to `/v1/auth/google`.
- **App Check.** Add Firebase App Check (Play Integrity) and set `TokenHolder.appCheck` in `ServiceLocator.init`.
- **Signing key.** Replace `app/debug.keystore` with your own upload key before publishing on the Play Store.
- **Privacy pages.** Set real privacy and terms pages and a grievance email (Play Store and IT Rules).

## 8. Version 2 additions

| Endpoint | What it is |
|---|---|
| `GET /v1/keys` | Post-quantum public keys (X25519 + ML-KEM-768), signed with ML-DSA-65. Pin the signer with `bs.pqSigningKey`. |
| `POST /v1/cases` with `"sealed": {…}` | Case details sealed on the phone (see `app/pq.py`, `PqEnvelope.kt`); `slots` is then empty. Production refuses unsealed cases. |
| `GET /v1/config` → `live_voice` | `true` when the server has a Gemini key and can run natural voice. |
| `WS /v1/live?agent=&lang=&session=` | Natural voice. Binary frames: 16 kHz mono 16-bit PCM up, 24 kHz down. Text frames: the events below. Closes with 4503 when natural voice is off (the app falls back to `/v1/voice`). |

New events on both sockets:
```json
{"type": "route", "service": "Rail"}
{"type": "draft", "id": "draft-rail_139_sms", "template": "rail_139_sms", "channel": "sms", "to": "139",
 "title": "SMS to 139, ready to send", "action": "Open SMS", "subject": "", "body": "WATER: PNR 4521367890, …",
 "fields": [{"label": "PNR", "value": "452 136 7890"}], "primary": true}
{"type": "transcript", "id": "live-a3", "role": "agent", "text": "Hmm… PNR char paanch…"}   // live only
{"type": "interrupted"}                                                                    // live only: stop playback
{"type": "guard", "id": "g3", "text": "I stopped that reply because it broke a safety rule."}
```
`channel` is `call | sms | email | web | share`. `to` is always an allow-listed helpline or official site (empty for
email and share); the app re-checks this before any button works.
