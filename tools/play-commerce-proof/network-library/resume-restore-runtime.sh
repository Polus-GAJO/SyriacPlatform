#!/usr/bin/env bash
# Resume existing no-traffic runtime revision ONLY. No deployment, build,
# database or Play mutation. Validate the exact immutable revisions and route.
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
[[ -f "$STATE/target.txt" && -f "$STATE/image.txt" && -f "$STATE/quiesced-at.txt" && -d "$STATE/migration-attempted" && -d "$STATE/runtime-attempted" ]] || die 'No retained migration and attempted runtime state.'
[[ "$(cat "$STATE/target.txt")" == "$DB" ]] || die 'Target changed.'
IMAGE="$(cat "$STATE/image.txt")"
STAGE="$(mktemp -d)"
trap 'rm -rf -- "$STAGE"' EXIT
http(){ curl -sS --max-time 30 -o /dev/null -w '%{http_code}' -X POST -H 'Content-Type: application/json' -d '{}' "$1"; }
worker_ready(){ [[ "$(http "$WORKER/restore")" == 401 && "$(http "$WORKER/batch")" == 400 ]]; }
describe_service(){ gcloud run services describe "$SERVICE" --project="$PROJECT" --region="$REGION" --format=json > "$STAGE/service.json"; }
describe_revision(){ gcloud run revisions describe "$1" --project="$PROJECT" --region="$REGION" --format=json > "$2"; }
# Poll reconciliation rather than assuming the service has already updated
# all status fields at the instant the no-traffic create command returns.
runtime_traffic(){
  local expected="$1" i
  for ((i=0;i<10;i++)); do
    if describe_service && node "$GUARD" runtime-routing "$STAGE/service.json" "$expected" > /dev/null 2>"$STAGE/guard.err"; then
      return 0
    fi
    sleep 3
  done
  cat "$STAGE/guard.err" >&2
  # Only safe routing metadata; never print the template environment or secrets.
  node -e 'const r=JSON.parse(require("node:fs").readFileSync(process.argv[1],"utf8"));console.log(JSON.stringify({generation:r.metadata?.generation,observedGeneration:r.status?.observedGeneration,templateRevision:r.spec?.template?.metadata?.name,created:r.status?.latestCreatedRevisionName,ready:r.status?.latestReadyRevisionName,conditions:r.status?.conditions?.map(c=>({type:c.type,status:c.status})),desired:r.spec?.traffic,observed:r.status?.traffic},null,2));' "$STAGE/service.json" >&2 || true
  return 1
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
worker_ready || die 'Runtime Worker phase not ready.'
describe_revision "$BASELINE" "$STAGE/base.json"
INSTALLATION="$(node "$GUARD" baseline "$STAGE/base.json")" || die 'Original baseline identity refused.'
describe_revision "$QUIET" "$STAGE/quiet.json"
node "$GUARD" quiet "$STAGE/quiet.json" "$IMAGE" >/dev/null || die 'Quiescence image refused.'
describe_revision "$MIGRATION" "$STAGE/migration.json"
node "$GUARD" migration "$STAGE/migration.json" "$INSTALLATION" "$IMAGE" >/dev/null || die 'Migration revision refused.'
unset INSTALLATION
describe_revision "$REV" "$STAGE/runtime.json"
node "$GUARD" runtime "$STAGE/runtime.json" "$IMAGE" >/dev/null || die 'Existing runtime revision refused.'
runtime_traffic "$QUIET" || die 'Quiescent traffic or runtime identity not confirmed; no traffic change.'
phase_health RESTORE_TEST_QUIESCENT || die 'Quiescent health not confirmed.'
echo 'EXISTING READY RUNTIME REVISION / EXACT CERTIFICATES / IMMUTABLE IMAGE VERIFIED'
echo 'Only route 100 percent of the isolated TEST service to that revision. No redeployment.'
read -r -p 'Type ACTIVATE RESTORE HOST to continue: ' answer
[[ "$answer" == 'ACTIVATE RESTORE HOST' ]] || die 'Cancelled.'
worker_ready || die 'Worker phase changed.'
runtime_traffic "$QUIET" || die 'Quiescent traffic or runtime identity changed.'
describe_revision "$REV" "$STAGE/runtime.json"
node "$GUARD" runtime "$STAGE/runtime.json" "$IMAGE" >/dev/null || die 'Runtime revision refused.'
route "$REV"
runtime_traffic "$REV" || die 'Runtime traffic not confirmed; do not rerun blindly.'
phase_health RESTORE_TEST_RUNTIME_READY || die 'Runtime health not confirmed; do not rerun blindly.'
for path in /v1/restore/challenge /v1/download/challenge; do
  [[ "$(http "$ROOT$path")" == 403 ]] || die 'Anonymous runtime refusal not confirmed.'
done
for path in /v1/purchase/challenge /v1/purchase/reconcile /v1/migration/challenge /v1/migration/submit /v1/diagnostic/integrity /v1/free-download/challenge; do
  [[ "$(http "$ROOT$path")" == 400 ]] || die 'Non-runtime route not refused.'
done
echo 'RESTORE RUNTIME HOST READY / EXACT CERTIFICATES PINNED / ANONYMOUS HTTP 403 / CHECKOUT CLOSED'
echo 'NO PLAY WRITE / NO REAL ENTITLEMENT / OLD D1 RETAINED'
echo 'STOP: preserve original phone data until the final restore test is reviewed.'
