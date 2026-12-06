#!/usr/bin/env bash
# Deploy the BoloSahayak API to Cloud Run (Mumbai) with Firestore and Secret Manager.
# Usage: PROJECT=my-project ./deploy/gcp/deploy.sh
set -euo pipefail

PROJECT="${PROJECT:?set PROJECT to your Google Cloud project id}"
REGION="${REGION:-asia-south1}"
SERVICE="${SERVICE:-bolosahayak-api}"
SA="bs-api@${PROJECT}.iam.gserviceaccount.com"
cd "$(dirname "$0")/../.."

gcloud config set project "$PROJECT"
gcloud services enable run.googleapis.com firestore.googleapis.com secretmanager.googleapis.com \
  artifactregistry.googleapis.com cloudbuild.googleapis.com

# 1. Firestore (Native mode). Only one database per project is free, so use (default).
gcloud firestore databases describe --database='(default)' >/dev/null 2>&1 || \
  gcloud firestore databases create --location="$REGION" --type=firestore-native

# Expire one-time codes and sign-in tokens automatically (TTL on the `expires` field).
for c in otp tokens; do
  gcloud firestore fields ttls update expires --collection-group="$c" --enable-ttl --async || true
done

# 2. A service account that can only use Firestore and read its own secrets.
gcloud iam service-accounts describe "$SA" >/dev/null 2>&1 || \
  gcloud iam service-accounts create bs-api --display-name "BoloSahayak API"
gcloud projects add-iam-policy-binding "$PROJECT" --member "serviceAccount:$SA" --role roles/datastore.user --condition=None >/dev/null

# 3. Secrets. The field key encrypts every case; losing it makes stored cases unreadable.
ensure_secret() {
  local name=$1 value=${2:-}
  if ! gcloud secrets describe "$name" >/dev/null 2>&1; then
    [ -n "$value" ] || { echo "Secret $name is missing. Create it: printf '%s' VALUE | gcloud secrets create $name --data-file=-"; return 1; }
    printf '%s' "$value" | gcloud secrets create "$name" --data-file=- --replication-policy=automatic
  fi
  gcloud secrets add-iam-policy-binding "$name" --member "serviceAccount:$SA" --role roles/secretmanager.secretAccessor >/dev/null
}
ensure_secret bs-field-key "$(python3 -c 'import os,base64;print(base64.b64encode(os.urandom(32)).decode())')"
SECRETS="BS_FIELD_KEY=bs-field-key:latest"
for s in bs-gemini-key:BS_GEMINI_API_KEY bs-sms-webhook-secret:BS_SMS_WEBHOOK_SECRET bs-twilio-token:BS_TWILIO_TOKEN; do
  name=${s%%:*}; env=${s##*:}
  if gcloud secrets describe "$name" >/dev/null 2>&1; then
    ensure_secret "$name"; SECRETS="$SECRETS,$env=$name:latest"
  fi
done

# 4. Build and deploy. min-instances 0 keeps it inside the free tier; max 3 caps the bill.
gcloud run deploy "$SERVICE" \
  --source . --region "$REGION" --service-account "$SA" \
  --allow-unauthenticated --min-instances 0 --max-instances 3 \
  --session-affinity --cpu 1 --memory 512Mi --concurrency 80 --timeout 3600 \
  --set-env-vars "BS_ENV=prod,BS_STORE=firestore,BS_GCP_PROJECT=$PROJECT,BS_APP_CHECK=${APP_CHECK:-log},BS_SMS_PROVIDER=${SMS_PROVIDER:-webhook},BS_SMS_WEBHOOK_URL=${SMS_WEBHOOK_URL:-},BS_GOOGLE_CLIENT_ID=${GOOGLE_CLIENT_ID:-}" \
  --set-secrets "$SECRETS"

URL=$(gcloud run services describe "$SERVICE" --region "$REGION" --format 'value(status.url)')
echo
echo "API:            $URL/v1/"
echo "Health:         $URL/healthz"
echo "Delete account: $URL/delete-account   (paste into Play Console › Data safety)"
echo "Set in the app: bs.apiBaseUrl=$URL/v1/  and  bs.useFakeBackend=false"
