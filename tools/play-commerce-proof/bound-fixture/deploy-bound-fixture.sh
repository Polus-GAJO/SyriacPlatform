#!/usr/bin/env bash
# Only the new isolated test service, with an expiring app-layer pairing.
set -euo pipefail
umask 077
PROJECT=syriacplatform-commerce-test
REGION=europe-west1
SERVICE=syriac-commerce-bound-fixture
RUNTIME="syriac-commerce-runtime@$PROJECT.iam.gserviceaccount.com"
BUILDER="syriac-commerce-builder@$PROJECT.iam.gserviceaccount.com"
SECRET=syriac-bound-fixture-authority-v1
PIN=3059301306072a8648ce3d020106082a8648ce3d0301070342000403e9deae607b7ecea1c54ac1c5b6f5ed1383b045a3af07ae411eab1626304c7492a830ae2a58411dfc63ae45613d38693750e9cf47093718b8e1d7179e8fe072
ROOT_URL="https://$SERVICE-686953482788.$REGION.run.app"
WORKER=https://syriac-commerce-bound-fixture.poles-gajuo.workers.dev/ledger
DIR="$HOME/.syriac-bound-fixture"
KEY="$DIR/authority.pem"
HERE="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
SOURCE="$(dirname -- "$HERE")"
die(){ echo "STOP: $1" >&2; exit 2; }
[[ "$(gcloud projects describe "$PROJECT" --format='value(projectNumber)')" == 686953482788 ]] || die 'wrong project'
BILLING="$(gcloud billing projects describe "$PROJECT" --format='value(billingEnabled)')"
[[ "${BILLING,,}" == true ]] || die 'billing disabled'
[[ "$(gcloud iam service-accounts describe "$RUNTIME" --project="$PROJECT" --format='value(uniqueId)')" == 105590479189381455548 ]] || die 'wrong runtime'
[[ -f "$KEY" ]] || die 'missing original test authority key'
chmod 600 "$KEY"
spki(){ openssl pkey -in "$1" -pubout -outform DER | od -An -v -tx1 | tr -d ' \n'; }
[[ "$(spki "$KEY")" == "$PIN" ]] || die 'authority public key does not match v4'
HTTP="$(curl -sS --max-time 30 -o /dev/null -w '%{http_code}' -X POST -H 'Content-Type: application/json' -d '{}' "$WORKER")"
[[ "$HTTP" == 401 ]] || die 'Worker not ready'
echo 'TEST AUTHORITY PIN / RUNTIME / WORKER VERIFIED'
echo 'New internet-reachable TEST service; all purchase and download requests need the temporary pairing code and signed installation proof.'
echo 'Cloud Run, Build, Registry and Secret Manager may incur costs. Max one instance is NOT a spending cap.'
read -r -p 'Type DEPLOY BOUND TEST to continue: ' answer
[[ "$answer" == 'DEPLOY BOUND TEST' ]] || die 'cancelled'
gcloud services enable secretmanager.googleapis.com --project="$PROJECT"
if ! gcloud secrets describe "$SECRET" --project="$PROJECT" >/dev/null 2>&1; then
  gcloud secrets create "$SECRET" --project="$PROJECT" --replication-policy=automatic --data-file="$KEY"
fi
# Check secret version 1 without printing private key or writing it into the source tree.
REMOTE_PIN="$(gcloud secrets versions access 1 --secret="$SECRET" --project="$PROJECT" | openssl pkey -pubout -outform DER | od -An -v -tx1 | tr -d ' \n')"
[[ "$REMOTE_PIN" == "$PIN" ]] || die 'existing secret does not match pinned authority'
gcloud secrets add-iam-policy-binding "$SECRET" --project="$PROJECT" \
  --member="serviceAccount:$RUNTIME" --role=roles/secretmanager.secretAccessor --condition=None >/dev/null
STAGE="$(mktemp -d)"
trap 'rm -rf -- "$STAGE"' EXIT
mkdir "$STAGE/bound-fixture" "$STAGE/cloud-run-fixture" "$STAGE/runtime-d1-fixture"
cp "$SOURCE/verify-fixture-purchase.mjs" "$SOURCE/live-fixture-purchase.mjs" "$STAGE/"
cp "$SOURCE/cloud-run-fixture/server.mjs" "$STAGE/cloud-run-fixture/"
cp "$SOURCE/runtime-d1-fixture/wire.mjs" "$SOURCE/runtime-d1-fixture/send.mjs" "$STAGE/runtime-d1-fixture/"
for f in service protocol provider license fulfillment artifact ledger-wire; do cp "$HERE/$f.mjs" "$STAGE/bound-fixture/"; done
cp "$HERE/Dockerfile" "$STAGE/Dockerfile"
# New ephemeral secret; only its digest enters the revision settings. Never add to Git or chat.
PAIR="$(openssl rand -hex 32)"
HASH="$(printf '%s' "$PAIR" | sha256sum | cut -d' ' -f1)"
EXPIRES="$(( $(date +%s) * 1000 + 8 * 60 * 60 * 1000 ))"
printf '%s\n' "$PAIR" > "$DIR/pairing-code.txt"
unset PAIR
gcloud run deploy "$SERVICE" --project="$PROJECT" --region="$REGION" \
  --source="$STAGE" --service-account="$RUNTIME" \
  --build-service-account="projects/$PROJECT/serviceAccounts/$BUILDER" \
  --allow-unauthenticated --invoker-iam-check --ingress=all \
  --min-instances=0 --max-instances=1 --cpu=1 --memory=512Mi \
  --concurrency=2 --timeout=240 --port=8080 \
  --set-env-vars="FIXTURE_PAIRING_HASH=$HASH,FIXTURE_PAIRING_EXPIRES=$EXPIRES,FIXTURE_AUTHORITY_SPKI=$PIN,FIXTURE_ACK_ENABLED=true" \
  --set-secrets="FIXTURE_AUTHORITY_KEY=$SECRET:1" --quiet
health="$(curl -sS --max-time 60 "$ROOT_URL/health")"
[[ "$health" == *'"status":"BOUND_TEST_HEALTH"'* ]] || die 'unexpected v4 service or health response'
HTTP="$(curl -sS --max-time 30 -o /dev/null -w '%{http_code}' -X POST -H 'Content-Type: application/json' -d '{}' "$ROOT_URL/challenge")"
[[ "$HTTP" == 401 ]] || die 'anonymous challenge not rejected'
echo 'BOUND TEST SERVICE HEALTH OK / UNPAIRED HTTP 401'
echo 'PAIRING CODE SAVED LOCALLY (8 HOURS). Do not send code in chat.'
echo 'Only when ready to test on installed v4: cat ~/.syriac-bound-fixture/pairing-code.txt'
echo 'NO PURCHASE OR PLAY WRITE HAS BEEN PERFORMED'
