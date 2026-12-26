#!/usr/bin/env bash
# Existing corrected service only. Open one time-limited test checkout; restore
# the original read-only revision immediately after the test or on failure.
set -euo pipefail
umask 077
PROJECT=syriacplatform-commerce-test
REGION=europe-west1
SERVICE=syriac-commerce-network-library
BASELINE="$SERVICE-00003-tn9"
ROOT=https://syriac-commerce-network-library-686953482788.europe-west1.run.app
HERE="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
die(){ echo "STOP: $1" >&2; exit 2; }
[[ $# == 1 && ( "$1" == open || "$1" == close ) ]] || die 'Specify open or close.'
[[ "$(gcloud projects describe "$PROJECT" --format='value(projectNumber)')" == 686953482788 ]] || die 'wrong project'
[[ "$(gcloud iam service-accounts describe "syriac-commerce-runtime@$PROJECT.iam.gserviceaccount.com" --project="$PROJECT" --format='value(uniqueId)')" == 105590479189381455548 ]] || die 'wrong runtime'
STAGE="$(mktemp -d)"
trap 'rm -rf -- "$STAGE"' EXIT
describe_service(){ gcloud run services describe "$SERVICE" --project="$PROJECT" --region="$REGION" --format=json > "$STAGE/service.json"; }
describe_revision(){ gcloud run revisions describe "$1" --project="$PROJECT" --region="$REGION" --format=json > "$2"; }
active(){ describe_service && node "$HERE/checkout-window.mjs" active "$STAGE/service.json"; }
route(){ gcloud run services update-traffic "$SERVICE" --project="$PROJECT" --region="$REGION" --to-revisions="$1=100" --quiet; }
health(){
  local expected="$1" h status
  h="$(curl -fsS --max-time 60 "$ROOT/health")" || return 1
  [[ "$h" == '{"status":"NETWORK_FIXTURE_READY","testOnly":true,"generation":2,"catalogSha256":"6c2297ceeff5d97c5986eb6f96c196fa0bd23b5ce1a5f43d52398ac9f22834fc"}' ]] || return 1
  status="$(curl -sS --max-time 30 -o /dev/null -w '%{http_code}' -X POST -H 'Content-Type: application/json' -d '{}' "$ROOT/v1/fixture/readiness")" || return 1
  echo "FIXTURE READINESS HTTP $status (expected $expected)"
  [[ "$status" == "$expected" ]]
}
describe_revision "$BASELINE" "$STAGE/base.json"
node "$HERE/checkout-window.mjs" baseline "$STAGE/base.json"
CURRENT="$(active)"
if [[ "$1" == close ]]; then
  if [[ "$CURRENT" != "$BASELINE" ]]; then
    describe_revision "$CURRENT" "$STAGE/current.json"
    node "$HERE/checkout-window.mjs" candidate "$STAGE/base.json" "$STAGE/current.json" "$CURRENT"
    route "$BASELINE"
  fi
  [[ "$(active)" == "$BASELINE" ]] || die 'Read-only traffic not confirmed. Remove Play write permission immediately.'
  health 429 || die 'Read-only route restored but health not confirmed. Remove Play write permission.'
  echo 'CHECKOUT WINDOW CLOSED / READONLY ROUTE RESTORED / REMOVE TEMPORARY PLAY PERMISSION NOW'
  exit 0
fi
[[ "$CURRENT" == "$BASELINE" ]] || die 'Checkout already routed. Do not launch another purchase.'
# Require that no other revision was deployed since this known read-only baseline.
node -e 'const s=JSON.parse(require("node:fs").readFileSync(process.argv[1],"utf8"));if(s.status?.latestCreatedRevisionName!==process.argv[2]||s.status?.latestReadyRevisionName!==process.argv[2])process.exit(1)' "$STAGE/service.json" "$BASELINE" || die 'Revision changed or checkout was already prepared. Do not retry blindly.'
health 429 || die 'Corrected read-only health not confirmed.'
echo 'One synthetic license-tester checkout only. One durable acknowledgement attempt. No real payment.'
echo 'Existing image, D1 and keys unchanged; one-hour expiry; no Cloud Build.'
read -r -p 'Type OPEN ONE TEST CHECKOUT to continue: ' answer
[[ "$answer" == 'OPEN ONE TEST CHECKOUT' ]] || die cancelled
NOW="$(date +%s)"
DEADLINE="$(( (NOW+3600)*1000 ))"
SUFFIX="paid-$NOW"
REV="$SERVICE-$SUFFIX"
# Stage without traffic. The original read-only revision remains active until
# exact deployed identity and unchanged configuration have been checked.
gcloud run services update "$SERVICE" --project="$PROJECT" --region="$REGION" --no-traffic --revision-suffix="$SUFFIX" --update-env-vars="NETWORK_ACK_UNTIL=$DEADLINE" --quiet
describe_revision "$REV" "$STAGE/new.json"
node "$HERE/checkout-window.mjs" candidate "$STAGE/base.json" "$STAGE/new.json" "$REV" "$DEADLINE"
[[ "$(active)" == "$BASELINE" ]] || die 'Unexpected traffic; remove temporary Play permission.'
if ! route "$REV" || [[ "$(active)" != "$REV" ]] || ! health 403; then
  echo 'CHECKOUT ROUTING/HEALTH NOT CONFIRMED. Restoring read-only route.' >&2
  route "$BASELINE" || true
  die 'Do not buy. Remove temporary Play permission and report status.'
fi
echo 'ONE TEST CHECKOUT WINDOW OPEN / ONE ACKNOWLEDGEMENT MAXIMUM / NO PURCHASE PERFORMED'
echo 'Complete the test now; close immediately afterwards with checkout-window.sh close.'
