#!/usr/bin/env bash
# Upgrade the existing private closed service with exact staged readiness.
# No IAM grant, data mutation, public access, checkout, or Play permissions.
set -euo pipefail
set +x
umask 077
cd "$(dirname "${BASH_SOURCE[0]}")/../.."
root="$PWD"
project=syriacplatform-commerce-prod
number=879756913301
region=europe-west1
service=syriac-occasion-production
revision="$service-staged-v1"
old_revision="$service-closed-v1"
runtime="syriac-occasion-runtime@$project.iam.gserviceaccount.com"
builder="syriac-occasion-builder@$project.iam.gserviceaccount.com"
secret=syriac-occasion-production-authority-v1
runtime_secret=syriac-occasion-production-runtime-v1
worker=https://syriac-occasion-production-bridge.poles-gajuo.workers.dev
state="$HOME/.syriac-occasion-production-v1"
held="$root/tools/occasion-production/held-deploy-check.mjs"
check="$root/tools/occasion-production/staged-deploy-check.mjs"
receipt="$state/staged-host-deploy-v1"
stop(){ echo "STOP: $*" >&2; exit 1; }
trap 'echo "STOP: staged deployment incomplete. Preserve resources and inspect before retrying." >&2' ERR
[[ $# -eq 0 && -f "$state/project-number" && -f "$state/authority-spki" &&
   -f "$state/held-service-url" && -f "$state/runtime-config-v1.sha256" && -f "$state/closed-host-deploy-v1" ]] || stop 'Production receipts required.'
[[ "$(cat "$state/project-number")" == "$number" && "$(gcloud projects describe "$project" --format='value(projectNumber)')" == "$number" ]] || stop 'Production project refused.'
[[ "$(cat "$state/closed-host-deploy-v1")" == "$old_revision" ]] || stop 'Closed baseline receipt refused.'
node "$held" pin < "$state/authority-spki"
mkdir "$state/staged-deploy.lock" || stop 'Deployment lock exists.'
stage=''
trap 'unset token; if [[ -n "$stage" ]]; then rm -rf -- "$stage"; fi; rmdir "$state/staged-deploy.lock"' EXIT
for item in syriac-occasion-runtime:106981370180677340134 syriac-occasion-builder:115632079206333635337 syriac-occasion-play-read:107253850214374860027 syriac-occasion-play-ack:111050060540464393672; do
  [[ "$(gcloud iam service-accounts describe "${item%:*}@$project.iam.gserviceaccount.com" --project="$project" --format='value(uniqueId)')" == "${item#*:}" ]] || stop 'Production service account changed.'
done
gcloud secrets describe "$secret" --project="$project" --format=json | node "$held" metadata
gcloud secrets versions list "$secret" --project="$project" --format=json | node "$held" versions
gcloud secrets versions access 1 --secret="$secret" --project="$project" |
  node tools/occasion-production/authority-identity.mjs public | node "$held" pin
node "$check" runtime-config "$state/runtime-config-v1.sha256"
project_policy(){ gcloud projects get-iam-policy "$project" --format=json | node "$held" project-policy; }
secret_policy(){ gcloud secrets get-iam-policy "$1" --project="$project" --format=json | node "$held" secret-policy; }
private_policy(){ gcloud run services get-iam-policy "$service" --project="$project" --region="$region" --format=json | node "$check" private-policy; }
describe(){ gcloud run services describe "$service" --project="$project" --region="$region" --format=json; }
[[ "$(project_policy)" == PRESENT && "$(secret_policy "$secret")" == PRESENT && "$(secret_policy "$runtime_secret")" == PRESENT ]] || stop 'Existing dedicated roles changed.'
private_policy
for route in probe closed batch staged; do
  [[ "$(curl -sS -o /dev/null -w '%{http_code}' --max-time 20 -X POST -H 'Content-Type: application/json' -d '{}' "$worker/$route")" == 401 ]] || stop 'Staged production Worker not confirmed.'
done
url="$(cat "$state/held-service-url")"
# Never use an identity token against an unverified URL.
current="$(describe)"
if [[ -f "$receipt" ]]; then
  [[ "$(cat "$receipt")" == "$revision" ]] || stop 'Deployment receipt changed.'
  [[ "$(printf '%s' "$current" | node "$check" service)" == "$url" ]] || stop 'Recorded staged revision not ready; inspect before retry.'
  [[ "$(secret_policy "$runtime_secret")" == PRESENT ]] || stop 'Runtime grant missing.'
else
  baseline="$(printf '%s' "$current" | node "$check" baseline)"
  [[ "$baseline" == "$url" ]] || stop 'Closed baseline URL changed.'
  revisions="$(gcloud run revisions list --service="$service" --project="$project" --region="$region" --format='value(metadata.name)')"
  if grep -Fxq "$revision" <<< "$revisions"; then stop 'Unrecorded staged revision exists.'; fi
  grep -Fxq "$old_revision" <<< "$revisions" || stop 'Original closed revision missing.'
  echo 'Update the existing PRIVATE production Cloud Run service; preserve the prior revision and both secret versions.'
  echo 'Verify all three staged objects and their exact signed bytes. Checkout and downloads remain closed. No new IAM grant, Play write or R2 write. Cloud usage may incur charges.'
  read -r -p 'Type DEPLOY STAGED PRODUCTION HOST to continue: ' answer
  [[ "$answer" == 'DEPLOY STAGED PRODUCTION HOST' ]] || stop 'Cancelled.'
  [[ "$(describe | node "$check" baseline)" == "$baseline" && "$(secret_policy "$runtime_secret")" == PRESENT &&
     "$(project_policy)" == PRESENT && "$(secret_policy "$secret")" == PRESENT ]] || stop 'Baseline changed.'
  private_policy
  node "$check" runtime-config "$state/runtime-config-v1.sha256"
  (set -o noclobber; printf '%s\n' "$revision" > "$receipt")
  stage="$(mktemp -d)"
  mkdir -p "$stage/tools/occasion-production" "$stage/services/occasion-commerce"
  for f in deployment-identity.mjs held-wire.mjs held-client.mjs held-host.mjs authority-identity.mjs closed-wire.mjs runtime-config.mjs rpc-contract.mjs rpc-vocabulary.mjs r2-reader.mjs publication-envelope.mjs publication-r2.mjs audit-staged-publication.mjs staged-wire.mjs staged-host.mjs; do
    cp "tools/occasion-production/$f" "$stage/tools/occasion-production/$f"
  done
  for f in services/occasion-commerce/*.mjs; do
    [[ "$f" == *.test.mjs ]] || cp "$f" "$stage/services/occasion-commerce/"
  done
  cp services/occasion-commerce/production-publisher-pin.json "$stage/services/occasion-commerce/"
  cp tools/occasion-production/Dockerfile.staged "$stage/Dockerfile"
  gcloud run deploy "$service" --project="$project" --region="$region" \
    --source="$stage" --service-account="$runtime" --build-service-account="projects/$project/serviceAccounts/$builder" \
    --revision-suffix=staged-v1 --no-allow-unauthenticated --invoker-iam-check --ingress=all \
    --min-instances=0 --max-instances=1 --cpu=1 --memory=512Mi --concurrency=1 --timeout=900 --port=8080 --execution-environment=gen2 \
    --set-env-vars=PRODUCTION_PHASE=PRODUCTION_LEDGER_V1 \
    --set-secrets="/run/secrets/occasion-authority/config.json=$secret:1,/run/secrets/occasion-runtime/config.json=$runtime_secret:1" --quiet
  [[ "$(describe | node "$check" service)" == "$url" ]] || stop 'Staged service identity differs.'
  revisions="$(gcloud run revisions list --service="$service" --project="$project" --region="$region" --format='value(metadata.name)')"
  grep -Fxq "$old_revision" <<< "$revisions" || stop 'Prior revision not confirmed retained.'
fi
[[ "$(project_policy)" == PRESENT && "$(secret_policy "$secret")" == PRESENT && "$(secret_policy "$runtime_secret")" == PRESENT ]] || stop 'Dedicated roles changed.'
private_policy
code="$(curl -sS --max-time 30 -o /dev/null -w '%{http_code}' "$url/health")"
[[ "$code" == 401 || "$code" == 403 ]] || stop 'Anonymous service access not refused.'
token="$(gcloud auth print-identity-token)"
[[ "$token" =~ ^[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+$ ]] || stop 'Operator token refused.'
health="$(printf 'header = "Authorization: Bearer %s"\n' "$token" | curl --config - -fsS --max-time 900 "$url/health")"
printf '%s' "$health" | node "$check" health
for route in /v1/catalog /v1/purchase/challenge /v1/download; do
  code="$(printf 'header = "Authorization: Bearer %s"\n' "$token" | curl --config - -sS -o /dev/null -w '%{http_code}' --max-time 30 -X POST -H 'Content-Type: application/json' -d '{}' "$url$route")"
  [[ "$code" == 403 ]] || stop 'Held commerce route not refused.'
done
unset token
echo "PRODUCTION_HOST=$url"
printf '%s\n' "$health"
echo 'PRODUCTION STAGED HOST READY / FULL ARCHIVE READBACK / GATE CLOSED'
echo 'PRIVATE CLOUD RUN / DOWNLOAD AND CHECKOUT CLOSED / NO PLAY WRITE / NO REAL ENTITLEMENT'
