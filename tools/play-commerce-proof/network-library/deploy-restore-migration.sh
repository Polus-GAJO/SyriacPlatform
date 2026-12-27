#!/usr/bin/env bash
# Test-only staged migration. No Play writes, permission changes, key creation,
# legacy D1 changes, or production resources. Two resumable operator steps.
set -euo pipefail
umask 077
PROJECT=syriacplatform-commerce-test
REGION=europe-west1
NUMBER=686953482788
SERVICE=syriac-commerce-network-library
BASELINE="$SERVICE-00003-tn9"
QUIET="$SERVICE-restore-v4-quiet"
MIGRATION="$SERVICE-restore-v4-seed"
RUNTIME="syriac-commerce-runtime@$PROJECT.iam.gserviceaccount.com"
BUILDER="syriac-commerce-builder@$PROJECT.iam.gserviceaccount.com"
SECRET=syriac-network-library-fixture-v1
ROOT="https://$SERVICE-$NUMBER.$REGION.run.app"
WORKER=https://syriac-commerce-network-restore-ledger.poles-gajuo.workers.dev
DB=155c7abb-b471-4a74-b1e9-5d9b80135c07
DIR="$HOME/.syriac-network-library-v1"
PUBLIC="$DIR/corrected-public-v2/public"
STATE="$DIR/restore-v4-deploy"
HERE="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
REPO="$(cd -- "$HERE/../../.." && pwd)"
GUARD="$HERE/restore-deploy-guard.mjs"
die(){ echo "STOP: $1" >&2; exit 2; }
[[ $# == 1 && ( "$1" == quiesce || "$1" == migrate ) ]] || die 'Specify quiesce or migrate.'
[[ "$(gcloud projects describe "$PROJECT" --format='value(projectNumber)')" == "$NUMBER" ]] || die 'Wrong project.'
BILLING="$(gcloud billing projects describe "$PROJECT" --format='value(billingEnabled)')"
[[ "${BILLING,,}" == true ]] || die 'Billing disabled.'
[[ "$(gcloud iam service-accounts describe "$RUNTIME" --project="$PROJECT" --format='value(uniqueId)')" == 105590479189381455548 ]] || die 'Wrong runtime.'
[[ "$(gcloud services list --enabled --project="$PROJECT" --filter='config.name=playintegrity.googleapis.com' --format='value(config.name)')" == playintegrity.googleapis.com ]] || die 'Play Integrity API not enabled on linked test project.'
node "$HERE/verify-transition.mjs" "$DIR/public" "$PUBLIC" >/dev/null
http(){ curl -sS --max-time 30 -o /dev/null -w '%{http_code}' -X POST -H 'Content-Type: application/json' -d '{}' "$1"; }
[[ "$(http "$WORKER/batch")" == 401 && "$(http "$WORKER/restore")" == 400 ]] || die 'Seed Worker phase not ready.'
STAGE="$(mktemp -d)"
trap 'rm -rf -- "$STAGE"' EXIT
describe_service(){ gcloud run services describe "$SERVICE" --project="$PROJECT" --region="$REGION" --format=json > "$STAGE/service.json"; }
describe_revision(){ gcloud run revisions describe "$1" --project="$PROJECT" --region="$REGION" --format=json > "$2"; }
traffic(){ describe_service && node "$GUARD" traffic "$STAGE/service.json" "$1"; }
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
describe_revision "$BASELINE" "$STAGE/base.json"
INSTALLATION="$(node "$GUARD" baseline "$STAGE/base.json")" || die 'Original baseline identity refused.'
node --input-type=module -e "import {keyInfo} from '$REPO/services/occasion-commerce/installation-request.mjs'; keyInfo(process.argv[1])" "$INSTALLATION"
# Compare private values in memory, never print them or place them in the build.
gcloud secrets versions access 2 --secret="$SECRET" --project="$PROJECT" | node -e '
  const fs=require("node:fs"),crypto=require("node:crypto"),dir=process.argv[1],v=JSON.parse(fs.readFileSync(0,"utf8"));
  const pub=crypto.createPublicKey(v.decisionPem).export({format:"der",type:"spki"}).toString("hex");
  if(pub!==fs.readFileSync(dir+"/decision-spki.hex","utf8").trim()||v.sourceKey!==fs.readFileSync(dir+"/source-key.hex","utf8").trim()||
    !/^[a-f0-9]{32}$/.test(v.r2AccessKeyId)||!/^[a-f0-9]{64}$/.test(v.r2SecretAccessKey))process.exit(1);' "$DIR" || die 'Retained keys refused.'
gcloud secrets versions access 2 --secret="$SECRET" --project="$PROJECT" |
  node "$HERE/diagnose-retained-r2.mjs" "$PUBLIC/app-assets/commerce-network" || die 'Retained archive verification failed.'
COMMON=(--project="$PROJECT" --region="$REGION" --service-account="$RUNTIME"
  --ingress=all --min-instances=0 --max-instances=1 --cpu=1 --memory=512Mi
  --concurrency=2 --timeout=240 --port=8080 --no-traffic --quiet)
if [[ "$1" == quiesce ]]; then
  [[ ! -e "$STATE" ]] || die 'Retained deployment state already exists. Use migrate only if quiescent success was confirmed.'
  traffic "$BASELINE" || die 'Baseline is not the only active untagged revision.'
  [[ "$(curl -fsS --max-time 60 "$ROOT/health")" == '{"status":"NETWORK_FIXTURE_READY","testOnly":true,"generation":2,"catalogSha256":"6c2297ceeff5d97c5986eb6f96c196fa0bd23b5ce1a5f43d52398ac9f22834fc"}' ]] || die 'Baseline health refused.'
  [[ "$(http "$ROOT/v1/fixture/readiness")" == 429 ]] || die 'Read-only baseline readiness refused.'
  # Source staging is separate from all local authorization and author data.
  SRC="$STAGE/source"
  mkdir "$SRC"
  FILES=(services/occasion-commerce/{commerce-sql,catalog-binding,entitlement-decision,google-play-read,http-boundary,installation-request,occasion-ledger,paid-download,reconcile-purchase,sandbox-authority,scope,purchase-restore,play-integrity-admission}.mjs
    tools/play-commerce-proof/network-library/{d1-wire,d1-client,server,restore-phase-server,restore-migration-host,restore-runtime-host,restore-seed-client,restore-seed-wire,restore-runtime-client,restore-runtime-wire,restore-migration-gate,restore-integrity-diagnostic,restore-integrity-google,v3-restore-migration,v3-restore-migration-sql}.mjs
    tools/play-commerce-proof/cloud-run-fixture/server.mjs
    tools/play-commerce-proof/runtime-d1-fixture/{wire,send}.mjs
    tools/play-commerce-proof/{verify-fixture-purchase,live-fixture-purchase}.mjs)
  for f in "${FILES[@]}"; do mkdir -p "$SRC/$(dirname "$f")"; cp "$REPO/$f" "$SRC/$f"; done
  ASSET="$SRC/tools/play-commerce-proof/network-library/public-assets"
  mkdir "$ASSET"
  for f in config.json catalog.json catalog-signature.hex; do cp "$PUBLIC/app-assets/commerce-network/$f" "$ASSET/$f"; done
  cp "$HERE/Dockerfile.restore" "$SRC/Dockerfile"
  (cd "$SRC" && node --input-type=module -e "await import('./tools/play-commerce-proof/network-library/restore-phase-server.mjs')")
  echo 'ORIGINAL PHONE KEY / RETAINED AUTHORITY / READ ONLY R2 VERIFIED'
  echo 'Will build a secret-free quiescent revision, then route only the isolated test service to it.'
  echo 'Offline installed content remains; no new Play purchase or write.'
  read -r -p 'Type DEPLOY RESTORE MIGRATION to continue: ' answer
  [[ "$answer" == 'DEPLOY RESTORE MIGRATION' ]] || die 'Cancelled.'
  # Mark an attempted deployment before any write; never blindly recreate it.
  mkdir "$STATE"
  printf '%s\n' "$DB" > "$STATE/target.txt"
  gcloud run deploy "$SERVICE" "${COMMON[@]}" --revision-suffix=restore-v4-quiet \
    --source="$SRC" --build-service-account="projects/$PROJECT/serviceAccounts/$BUILDER" \
    --set-env-vars=RESTORE_TEST_PHASE=QUIESCE --clear-secrets --clear-volumes --clear-volume-mounts
  describe_revision "$QUIET" "$STAGE/quiet.json"
  IMAGE="$(node "$GUARD" quiet "$STAGE/quiet.json")" || die 'Quiesce revision refused.'
  traffic "$BASELINE" || die 'Traffic changed unexpectedly; do not rerun deployment.'
  printf '%s\n' "$IMAGE" > "$STATE/image.txt"
  route "$QUIET"
  traffic "$QUIET" || die 'Quiescent traffic not confirmed.'
  phase_health RESTORE_TEST_QUIESCENT || die 'Quiescent health not confirmed.'
  for path in /v1/purchase/challenge /v1/purchase/reconcile /v1/download/challenge /v1/restore/challenge /v1/migration/challenge; do
    [[ "$(http "$ROOT$path")" == 400 ]] || die 'Quiescent path not refused.'
  done
  date +%s > "$STATE/quiesced-at.txt"
  echo 'RESTORE QUIESCENT / OLD ROUTES CLOSED / NO KEYS MOUNTED'
  echo 'Next: bash tools/play-commerce-proof/network-library/deploy-restore-migration.sh migrate'
  exit 0
fi
# Require confirmed quiescence from the previous step. If interrupted while
# waiting, migrate can be restarted until the first migration deploy attempt.
[[ -f "$STATE/target.txt" && -f "$STATE/image.txt" && -f "$STATE/quiesced-at.txt" && ! -e "$STATE/migration-attempted" ]] || die 'No confirmed quiescence, or deployment already attempted.'
[[ "$(cat "$STATE/target.txt")" == "$DB" ]] || die 'Target changed.'
IMAGE="$(cat "$STATE/image.txt")"
STAMP="$(cat "$STATE/quiesced-at.txt")"
[[ "$STAMP" =~ ^[0-9]{10}$ ]] || die 'Invalid quiescent timestamp.'
traffic "$QUIET" || die 'Quiescent routing no longer confirmed.'
describe_revision "$QUIET" "$STAGE/quiet.json"
node "$GUARD" quiet "$STAGE/quiet.json" "$IMAGE" >/dev/null || die 'Quiescence image refused.'
phase_health RESTORE_TEST_QUIESCENT || die 'Quiescent health not confirmed.'
NOW="$(date +%s)"
[[ "$NOW" -ge "$STAMP" ]] || die 'Clock moved backwards.'
# Old requests have a 240-second request timeout and bounded outbound calls.
# Leave an additional minute before the separate migration phase. The
# migration itself independently reads the old source twice around Play read.
WAIT=$((STAMP+300-NOW))
if ((WAIT>0)); then
  echo "Waiting $WAIT seconds for previous test requests to drain..."
  sleep "$WAIT"
fi
traffic "$QUIET" || die 'Quiescent routing changed during drain.'
phase_health RESTORE_TEST_QUIESCENT || die 'Quiescent health changed during drain.'
[[ "$(http "$WORKER/batch")" == 401 && "$(http "$WORKER/restore")" == 400 ]] || die 'Seed Worker phase changed.'
mkdir "$STATE/migration-attempted" || die "Migration deployment already claimed."
# Use the identical image digest; no second build and no new keys.
gcloud run deploy "$SERVICE" "${COMMON[@]}" --revision-suffix=restore-v4-seed --image="$IMAGE" \
  --set-env-vars="RESTORE_TEST_PHASE=MIGRATION,RESTORE_TARGET_DB=$DB,RESTORE_ORIGINAL_SPKI=$INSTALLATION,RESTORE_LEGACY_QUIESCED=OPERATOR_VERIFIED_OLD_PRIMARY_QUIESCED" \
  --set-secrets="/run/secrets/network-fixture/config.json=$SECRET:2"
describe_revision "$MIGRATION" "$STAGE/migration.json"
node "$GUARD" migration "$STAGE/migration.json" "$INSTALLATION" "$IMAGE" >/dev/null || die 'Migration revision refused.'
traffic "$QUIET" || die 'Quiescent traffic changed.'
route "$MIGRATION"
traffic "$MIGRATION" || die 'Migration traffic not confirmed.'
phase_health RESTORE_TEST_MIGRATION_READY || die 'Migration health not confirmed.'
[[ "$(http "$ROOT/v1/migration/challenge")" == 403 && "$(http "$ROOT/v1/diagnostic/integrity")" == 403 ]] || die 'Anonymous migration or diagnostic refusal not confirmed.'
for path in /v1/purchase/challenge /v1/purchase/reconcile /v1/download/challenge /v1/restore/challenge; do
  [[ "$(http "$ROOT$path")" == 400 ]] || die 'Non-migration route not refused.'
done
echo 'RESTORE MIGRATION HOST READY / ANONYMOUS HTTP 403 / CHECKOUT AND DOWNLOAD CLOSED'
echo 'NO PLAY WRITE / NO REAL ENTITLEMENT / OLD D1 RETAINED'
echo 'STOP: wait for original-phone migration and review of native Integrity diagnostic.'
