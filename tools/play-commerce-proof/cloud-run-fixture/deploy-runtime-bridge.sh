#!/usr/bin/env bash
# Update only the approved existing private fixture. No IAM grants, keys or Play writes.
set -euo pipefail
PROJECT=syriacplatform-commerce-test
REGION=europe-west1
SERVICE=syriac-commerce-read-fixture
RUNTIME="syriac-commerce-runtime@$PROJECT.iam.gserviceaccount.com"
BUILDER="syriac-commerce-builder@$PROJECT.iam.gserviceaccount.com"
HERE="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
SOURCE="$(dirname -- "$HERE")"
[[ "$(gcloud projects describe "$PROJECT" --format='value(projectNumber)')" == '686953482788' ]] ||
  { echo 'STOP: wrong project number.'; exit 2; }
BILLING="$(gcloud billing projects describe "$PROJECT" --format='value(billingEnabled)')"
[[ "${BILLING,,}" == true ]] || { echo 'STOP: billing not enabled.'; exit 2; }
read -r -p 'Paste WORKER_ENDPOINT (URL only): ' ENDPOINT
ENDPOINT="${ENDPOINT#WORKER_ENDPOINT=}"
ENDPOINT="${ENDPOINT%/}"
if [[ "$ENDPOINT" != */observe ]]; then ENDPOINT="$ENDPOINT/observe"; fi
[[ "$ENDPOINT" =~ ^https://syriac-commerce-runtime-proof\.[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\.workers\.dev/observe$ ]] ||
  { echo 'STOP: wrong Worker endpoint.'; exit 2; }
HTTP="$(curl --silent --show-error --max-time 30 --output /dev/null --write-out '%{http_code}' \
  --request POST --header 'Content-Type: application/json' --data '{}' "$ENDPOINT")"
[[ "$HTTP" == 401 ]] || { echo "STOP: anonymous Worker HTTP $HTTP, expected 401."; exit 2; }
echo 'ANONYMOUS WORKER HTTP 401'
# Check the current deployment before changing it. No privileges are added.
bash "$HERE/check-private-fixture.sh"
STAGE="$(mktemp -d)"
trap 'rm -rf -- "$STAGE"' EXIT
mkdir "$STAGE/cloud-run-fixture" "$STAGE/runtime-d1-fixture"
cp "$SOURCE/verify-fixture-purchase.mjs" "$SOURCE/live-fixture-purchase.mjs" "$STAGE/"
cp "$HERE/server.mjs" "$STAGE/cloud-run-fixture/"
cp "$HERE/Dockerfile" "$STAGE/Dockerfile"
cp "$SOURCE/runtime-d1-fixture/wire.mjs" "$SOURCE/runtime-d1-fixture/send.mjs" "$STAGE/runtime-d1-fixture/"
echo 'Deploying private test revision. Build, image storage and service usage may incur charges.'
gcloud run deploy "$SERVICE" --project="$PROJECT" --region="$REGION" \
  --source="$STAGE" --service-account="$RUNTIME" \
  --build-service-account="projects/$PROJECT/serviceAccounts/$BUILDER" \
  --no-allow-unauthenticated --invoker-iam-check --ingress=all \
  --min-instances=0 --max-instances=1 --cpu=1 --memory=512Mi \
  --concurrency=4 --timeout=100 --port=8080 --update-env-vars="FIXTURE_BRIDGE_ENDPOINT=$ENDPOINT" --quiet
bash "$HERE/check-private-fixture.sh"
echo 'PRIVATE RUNTIME BRIDGE DEPLOYED / READY FOR EXISTING ACKNOWLEDGED TEST ORDER'
