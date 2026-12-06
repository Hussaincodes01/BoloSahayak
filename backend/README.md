# BoloSahayak API

FastAPI backend for the BoloSahayak app: REST under `/v1`, the conversation socket at `/v1/voice`,
and the account-deletion page at `/delete-account`. The design is in `../docs/SYSTEM_DESIGN.md`.

## Run it on your own PC and use it from your phone (one file)

- **Windows:** double-click `START_SERVER.bat` in the project folder.
- **Mac/Linux:** run `./start_server.sh`.

You need Python 3.10+ (python.org). On first run it installs everything, makes your keys
(`backend/.env.local`, keep it private), asks for your **Gemini API key** (free at https://aistudio.google.com/apikey),
starts the server with a local database (`backend/data/`), opens a free Cloudflare tunnel and prints a **QR code**.
Scan it with your phone, install the app from that page if needed, tap **Open in BoloSahayak → Connect**.

- No SMS service is needed: use *Continue as guest*, or log in with the code printed in the server window.
- The tunnel address changes every time you start the server; scan the new QR code.
- `--gemini-key KEY` adds or replaces the key; `--no-tunnel` keeps it on this computer (emulator: `http://10.0.2.2:8080`).
- Back to demo mode on the phone: Profile › Privacy & terms › *Use demo mode*.

## Run it on your laptop for development (no keys needed)

```bash
cd backend
pip install -r requirements-dev.txt
uvicorn app.main:app --host 0.0.0.0 --port 8080 --reload
python -m pytest -q          # 20 tests: NLU, every REST endpoint, the three conversation flows
```

Then, in the app's `local.properties`:
```properties
bs.apiBaseUrl=http://10.0.2.2:8080/v1/     # emulator; use your laptop's LAN IP on a phone
bs.useFakeBackend=false
```
The login code is **123456** in dev. Everything is in memory and is gone when the server stops.
API docs: http://localhost:8080/docs

## Deploy to Google Cloud (free tier)

1. Create a project and link a billing account (Cloud Run needs one even inside the free tier).
   **Set a budget alert at ₹500** in Billing › Budgets first.
2. Install the gcloud CLI and log in: `gcloud auth login`.
3. Run:
   ```bash
   PROJECT=your-project-id SMS_WEBHOOK_URL=https://your-sms-function ./deploy/gcp/deploy.sh
   ```
   This turns on the services, creates the Firestore database in Mumbai, creates a locked-down service
   account, generates the field-encryption key in Secret Manager and deploys to Cloud Run with scale-to-zero.
4. Optional secrets, added before deploying:
   ```bash
   printf '%s' "$GEMINI_KEY" | gcloud secrets create bs-gemini-key --data-file=-
   printf '%s' "$WEBHOOK_SECRET" | gcloud secrets create bs-sms-webhook-secret --data-file=-
   ```
5. Put the printed URL in the app (`bs.apiBaseUrl`) and the `/delete-account` link in Play Console › Data safety.

**Never lose `bs-field-key`.** Every saved case is encrypted with it.

## Settings (`BS_` environment variables)

| Variable | Default | Meaning |
|---|---|---|
| `BS_ENV` | `dev` | `prod` refuses to start without a field key or with the console SMS sender |
| `BS_STORE` | `memory` | `firestore` in production |
| `BS_FIELD_KEY` | random per run (dev) | 32-byte base64 key for AES-256-GCM |
| `BS_GEMINI_API_KEY` | – | Turns on Gemini slot extraction and live-voice tokens |
| `BS_APP_CHECK` | `off` | `log` while testing, `enforce` once the app ships with App Check |
| `BS_SMS_PROVIDER` | `console` | `twilio` or `webhook` (a small function in front of a DLT-registered Indian SMS sender) |
| `BS_GOOGLE_CLIENT_ID` | – | Web client ID for Google sign-in |

The full list is in `.env.example`.

## Layout

```
app/
  main.py            app factory, JSON logging, security headers, /healthz, /delete-account
  config.py          settings and production checks
  deps.py            identity (install id, token, App Check), rate limits
  crypto.py          AES-GCM field encryption, HMAC lookups, hashing
  nlu.py             Hindi/Hinglish/English parsers (port of the app's RuleNlu, with fixes)
  agent/             topics (slots, prompts), extract (rules + Gemini), engine (the conversation)
  routes/            api.py (REST), voice.py (WebSocket)
  store/             memory.py (dev/tests), firestore.py (production)
  integrations.py    SMS, Gemini Live tokens, Google sign-in
deploy/gcp/deploy.sh
tests/
```
