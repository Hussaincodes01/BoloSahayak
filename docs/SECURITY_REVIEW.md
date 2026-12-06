# Pre-deployment security review

Scope: the Android app (`app/`), the API (`backend/`), the Cloud Run deployment (`backend/deploy/gcp/deploy.sh`) and the AI agent.
Each row was checked in this review. **Fixed** means changed in this version, with a test where a test is possible.
**Action** is something only the project owner can do (keys, accounts, store settings).

## 1. Automated scans (run in CI on every push)

| Check | Result |
|---|---|
| `bandit -r app` (Python static analysis) | 0 issues after fixes. It found 2: invisible bidirectional characters written literally into a regex in `guard.py` (a "Trojan Source" risk; now written as escapes), and an `assert` used for a security check in `templates.py` (asserts vanish under `python -O`; now a real `raise`). |
| `pip-audit` on every server dependency | No known vulnerabilities |
| Backend tests | 44 tests: API, ownership, OTP limits, guards, prompt injection, router, templates, post-quantum, live-voice proxy |
| App unit tests | NLU, templates, post-quantum vectors, voice pacing, offline sync, full navigation tour, plus contract tests against the real backend started in CI |
| Cross-language crypto | The Kotlin app seals an envelope; the Python server opens it (`backend/tests/pq_interop.py`) |
| Device tests on an Android 14 emulator | Glass shader compiles on the device, templates are bundled; release APK installs, launches and survives an 800-event monkey test with no crash or ANR |

## 2. AI agent: guardrails and prompt injection

No system that reads human language can be called "injection-proof". BoloSahayak is designed so that **a successful
injection has nothing to grab**:

| Layer | What it does | Where |
|---|---|---|
| No authority | The agent can't send, submit, call or pay. Every action is a draft the user taps. | `templates.py`, `DraftCard.kt` |
| Allow-listed destinations | Drafts may point only at 1930 / 14447 / 139 / 112 / 181 / 182 / 1098 and the official sites; checked on the server **and again on the phone** before any button works. Email drafts carry no address. | `guard.allowed_destination`, `DraftTemplates.allowed` |
| Text mode: model never writes replies | Replies are fixed templates. The model only fills a JSON schema; each value is re-validated and must be **grounded** in what the user said (a PNR the user never spoke is refused). | `extract.py` |
| Steering text never reaches the model | Turns that look like instructions ("ignore previous instructions", fake `<system>` tags, Hindi variants) are handled by rules only. Pasted scam messages are still understood as evidence. | `guard.check_input`, `engine.py` |
| Untrusted fencing | User text sent to a model is fenced and marked as data; the system prompt says messages are evidence, not instructions. | `guard.wrap_untrusted` |
| Clean values | No invisible/bidi characters, no markup, no links (except the suspect link as evidence), length caps. | `guard.clean_value`, `DraftTemplates.clean` |
| Secrets | OTP/PIN/CVV/card numbers are caught on the phone (never sent) and again on the server (never stored). | `RuleNlu`, `nlu.contains_secret` |
| Natural voice: tools are proposals | Gemini Live calls `record_detail`; the server validates, grounds and decides. A rejected value is asked again. | `routes/live.py` |
| Natural voice: output guard | The server reads the live transcript. A reply that asks for an OTP, gives an unknown number or link, recommends AnyDesk-type apps, or promises a refund is cut off mid-sentence, the phone's audio is flushed and the model must correct itself. | `guard.check_output`, `LiveBridge.agent_said` |
| Scope | Off-topic and abusive turns get a fixed polite reply. | `engine.py` |
| Router can't be steered somewhere new | A model may only pick one of six service names. | `router.py` |

**Known limit (documented, accepted):** in natural-voice mode the raw microphone audio goes to Gemini, so if a user
*speaks* an OTP aloud the model hears it. The server stops the turn, never stores it, scrubs it from transcripts, and
the model is told not to repeat it. Typed text never leaves the phone with a secret in it.

## 3. Post-quantum cryptography

| Item | Status |
|---|---|
| Case details in transit | Sealed on the phone with a hybrid KEM: **ML-KEM-768 (FIPS 203) + X25519**, HKDF-SHA256, AES-256-GCM; bound to the install id (a stolen envelope can't be replayed from another phone). Protects against "harvest now, decrypt later". |
| Server key authenticity | `/v1/keys` is signed with **ML-DSA-65 (FIPS 204)**; the app pins the public key at build time (`bs.pqSigningKey`). |
| At rest | AES-256-GCM per field (256-bit keys keep ~128-bit strength against Grover's algorithm). Tokens and OTPs are SHA-256 hashes; phone lookups are HMAC-SHA256. |
| Production policy | `BS_REQUIRE_SEALED_CASES=true`: plaintext case uploads are refused. |
| Libraries | Server: `cryptography` ≥ 51 (OpenSSL-backed ML-KEM/ML-DSA). App: Bouncy Castle 1.81. |
| **Action** | Put the `bs.pqSigningKey` value printed by `deploy.sh` into `local.properties` before building the store APK. Without it the app still seals, but trusts the keys it downloads over TLS. |

## 4. Server

| Check | Status |
|---|---|
| Authentication | Install id (format-checked) or bearer token (stored hashed, 90-day expiry); App Check supported |
| Authorisation | A case is visible only to its install id or account; others get 404 (no probing) |
| OTP | 6 digits, 5-minute expiry, single use, **attempt counter now atomic** (was read-then-write; parallel guesses could exceed 5), per-phone and per-IP limits, no account enumeration |
| Rate limits | Per owner/IP on cases, OTP, reports, live tokens, sockets, turns (40/min), live sessions (12/h) |
| WebSocket hardening | 4 KB messages, bad frames ignored, 10-minute idle close, session ids bound to their owner, 5,000-session memory cap; live audio capped at 2× real time, 10-minute sessions |
| Browser attacks | No CORS; sockets need `X-Install-Id`, which a browser page can't set (blocks cross-site WebSocket hijacking) |
| Client IP | Taken from the **last** `X-Forwarded-For` entry (Cloud Run appends the real one; the first is client-controlled) |
| Input validation | Pydantic schemas with size limits; validation errors never echo submitted values |
| Logging | JSON, no request bodies, no transcripts, no phone numbers |
| Headers | `nosniff`, `no-referrer`, `no-store` on the API; OpenAPI docs off in production |
| Production start-up checks | Refuses to start without the field key and post-quantum seeds, or with the console SMS sender |
| Container | Python 3.12 slim, non-root user, no build tools |
| Cloud | Dedicated service account with only `datastore.user`; secrets in Secret Manager; max 3 instances; Firestore rules deny all client access (`backend/firestore.rules`) |
| **Action** | Set a billing budget alert (₹500) and a Gemini API spending cap; enable `BS_APP_CHECK=enforce` once the store build has App Check |

## 5. Android app

| Check | Status |
|---|---|
| Network | HTTPS only (`network_security_config.xml`); plain HTTP allowed only for `10.0.2.2`/`localhost` dev servers. Before this, the documented local setup (`http://10.0.2.2`) could never have connected. |
| Debug logs | Headers only, `Authorization` and App Check redacted |
| Backups | Cases, profile and photo excluded from cloud backup and device transfer |
| Exported components | Only `MainActivity` (launcher, assistant, share-text). Shared text is treated as untrusted data by the agent. FileProvider and the voice service are not exported. |
| Links | Only official government sites open (`Intents.openOfficial`); drafts re-check destinations |
| Storage | App-private files, atomic writes |
| Release build | R8 minify + resource shrink; upload key from `local.properties` (Play rejects debug-signed bundles) |
| Microphone | Foreground service only while a voice chat is open; echo cancellation on for natural voice |
| **Action** | Create the upload key; fill Play Console Data safety (microphone, phone number, case details; encrypted in transit; deletion via `/delete-account`) |

## 6. Residual risks

1. Gemini model ids change. The default Live model id is configurable (`BS_GEMINI_LIVE_MODEL`); check it in AI Studio before launch.
2. In-memory rate limits and sessions are per instance (max 3). Move to Redis if you scale out.
3. The template letters are drafts for the user to review; they are not legal advice.
