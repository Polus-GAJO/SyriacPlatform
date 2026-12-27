#!/usr/bin/env bash
# Test-only runtime, after operator-reviewed migration and native Integrity verdict.
# Reuses the same immutable migration image, keys and D1. No build or Play write.
set -euo pipefail
umask 077
PROJECT=syriacplatform-commerce-test
REGION=europe-west1
NUMBER=686953482788
SERVICE=syriac-commerce-network-library
BASELINE="$SERVICE-00003-tn9"
QUIET="$SERVICE-restore-v4-quiet"
MIGRATION="$SERVICE-restore-v4-seed"
REV="$SERVICE-restore-v4-runtime"
RUNTIME="syriac-commerce-runtime@$PROJECT.iam.gserviceaccount.com"
SECRET=syriac-network-library-fixture-v1
ROOT="https://$SERVICE-$NUMBER.$REGION.run.app"
WORKER=https://syriac-commerce-network-restore-ledger.poles-gajuo.workers.dev
DB=155c7abb-b471-4a74-b1e9-5d9b80135c07
STATE="$HOME/.syriac-network-library-v1/restore-v4-deploy"
HERE="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
GUARD="$HERE/restore-deploy-guard.mjs"
die(){ echo "STOP: $1" >&2; exit 2; }
[[ $# == 0 ]] || die 'No arguments accepted.'
[[ "$(gcloud projects describe "$PROJECT" --format='value(projectNumber)')" == "$NUMBER" ]] || die 'Wrong project.'
BILLING="$(gcloud billing projects describe "$PROJECT" --format='value(billingEnabled)')"
[[ "${BILLING,,}" == true ]] || die 'Billing disabled.'
[[ "$(gcloud iam service-accounts describe "$RUNTIME" --project="$PROJECT" --format='value(uniqueId)')" == 105590479189381455548 ]] || die 'Wrong runtime.'
[[ "$(gcloud services list --enabled --project="$PROJECT" --filter='config.name=playintegrity.googleapis.com' --format='value(config.name)')" == playintegrity.googleapis.com ]] || die 'Play Integrity API not enabled.'
[[ -f "$STATE/target.txt" && -f "$STATE/image.txt" && -f "$STATE/quiesced-at.txt" && -d "$STATE/migration-attempted" && ! -e "$STATE/runtime-attempted" ]] || die 'No retained migration state, or runtime already attempted.'
[[ "$(cat "$STATE/target.txt")" == "$DB" ]] || die 'Target changed.'
IMAGE="$(cat "$STATE/image.txt")"
CERTS="$(node "$GUARD" certificates)"
STAGE="$(mktemp -d)"
trap 'rm -rf -- "$STAGE"' EXIT
http(){ curl -sS --max-time 30 -o /dev/null -w '%{http_code}' -X POST -H 'Content-Type: application/json' -d '{}' "$1"; }
worker_ready(){ [[ "$(http "$WORKER/restore")" == 401 && "$(http "$WORKER/batch")" == 400 ]]; }
describe_service(){ gcloud run services describe "$SERVICE" --project="$PROJECT" --region="$REGION" --format=json > "$STAGE/service.json"; }
describe_revision(){ gcloud run revisions describe "$1" --project="$PROJECT" --region="$REGION" --format=json > "$2"; }
traffic(){ describe_service && node "$GUARD" traffic "$STAGE/service.json" "$1"; }
latest(){
  node -e 'const r=JSON.parse(require("node:fs").readFileSync(process.argv[1],"utf8"));if(r.status?.latestCreatedRevisionName!==process.argv[2]||r.status?.latestReadyRevisionName!==process.argv[2])process.exit(1);' "$STAGE/service.json" "$1"
}
route(){ gcloud run services update-traffic "$SERVICE" --project="$PROJECT" --region="$REGION" --to-revisions="$1=100" --quiet; }
phase_health(){
  local label="$1" h
  for ((i=0;i<12;i++)); do
    h="$(curl -fsS --max-time 30 "$ROOT/health")" || h=''
    [[ "$h" == "{\"status\":\"$label\",\"testOnly\":true,\"noCheckout\":true}" ]] && return 0
    sleep 5
  done
  return 1
}
worker_ready || die 'Runtime Worker phase not ready. Complete the Windows step first.'
traffic "$MIGRATION" && latest "$MIGRATION" || die 'Unexpected Cloud Run revision or traffic.'
describe_revision "$BASELINE" "$STAGE/base.json"
INSTALLATION="$(node "$GUARD" baseline "$STAGE/base.json")" || die 'Original baseline identity refused.'
describe_revision "$QUIET" "$STAGE/quiet.json"
node "$GUARD" quiet "$STAGE/quiet.json" "$IMAGE" >/dev/null || die 'Quiescence image refused.'
describe_revision "$MIGRATION" "$STAGE/migration.json"
node "$GUARD" migration "$STAGE/migration.json" "$INSTALLATION" "$IMAGE" >/dev/null || die 'Migration revision refused.'
unset INSTALLATION
echo 'REVIEWED EXACT THREE NATIVE INTEGRITY CERTIFICATES / RETAINED IMAGE AND TARGET VERIFIED'
echo 'Continue only after the original phone displayed V3 TEST SOURCE MIGRATED and the Windows runtime Worker step succeeded.'
echo 'Will briefly route the TEST host to the secret-free quiet revision, then enable restore and paid test downloads only.'
echo 'No checkout, acknowledgement, new purchase or phone-data deletion. Cloud usage may incur charges.'
read -r -p 'Type DEPLOY RESTORE HOST to continue: ' answer
[[ "$answer" == 'DEPLOY RESTORE HOST' ]] || die 'Cancelled.'
worker_ready || die 'Worker phase changed.'
traffic "$MIGRATION" && latest "$MIGRATION" || die 'Traffic or revision changed.'
mkdir "$STATE/runtime-attempted" || die 'Runtime deployment already claimed.'
route "$QUIET"
traffic "$QUIET" && latest "$MIGRATION" || die 'Quiescent routing not confirmed.'
phase_health RESTORE_TEST_QUIESCENT || die 'Quiescent health not confirmed.'
COMMON=(--project="$PROJECT" --region="$REGION" --service-account="$RUNTIME"
  --ingress=all --min-instances=0 --max-instances=1 --cpu=1 --memory=512Mi
  --concurrency=2 --timeout=240 --port=8080 --no-traffic --quiet)
gcloud run deploy "$SERVICE" "${COMMON[@]}" --revision-suffix=restore-v4-runtime --image="$IMAGE" \
  --set-env-vars="^@^RESTORE_TEST_PHASE=RUNTIME@RESTORE_TARGET_DB=$DB@RESTORE_REVIEWED_CERTIFICATE_SET=$CERTS" \
  --set-secrets="/run/secrets/network-fixture/config.json=$SECRET:2"
describe_revision "$REV" "$STAGE/runtime.json"
node "$GUARD" runtime "$STAGE/runtime.json" "$IMAGE" >/dev/null || die 'Runtime revision refused.'
traffic "$QUIET" && latest "$REV" || die 'Quiescent traffic or runtime identity changed.'
worker_ready || die 'Worker phase changed.'
route "$REV"
traffic "$REV" && latest "$REV" || die 'Runtime traffic not confirmed.'
phase_health RESTORE_TEST_RUNTIME_READY || die 'Runtime health not confirmed.'
for path in /v1/restore/challenge /v1/download/challenge; do
  [[ "$(http "$ROOT$path")" == 403 ]] || die 'Anonymous runtime refusal not confirmed.'
done
for path in /v1/purchase/challenge /v1/purchase/reconcile /v1/migration/challenge /v1/migration/submit /v1/diagnostic/integrity /v1/free-download/challenge; do
  [[ "$(http "$ROOT$path")" == 400 ]] || die 'Non-runtime route not refused.'
done
echo 'RESTORE RUNTIME HOST READY / EXACT CERTIFICATES PINNED / ANONYMOUS HTTP 403 / CHECKOUT CLOSED'
echo 'NO PLAY WRITE / NO REAL ENTITLEMENT / OLD D1 RETAINED'
echo 'STOP: preserve original phone data until the final restore test is reviewed.'
