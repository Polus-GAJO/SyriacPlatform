#!/usr/bin/env bash
# Upgrade the private held service with the production runtime secret and
# closed bridge probe. No public access, checkout, Play permissions or upload.
set -euo pipefail
set +x
umask 077
cd "$(dirname "${BASH_SOURCE[0]}")/../.."
root="$PWD"
project=syriacplatform-commerce-prod
number=879756913301
region=europe-west1
service=syriac-occasion-production
revision="$service-closed-v1"
runtime="syriac-occasion-runtime@$project.iam.gserviceaccount.com"
builder="syriac-occasion-builder@$project.iam.gserviceaccount.com"
secret=syriac-occasion-production-authority-v1
runtime_secret=syriac-occasion-production-runtime-v1
worker=https://syriac-occasion-production-bridge.poles-gajuo.workers.dev
state="$HOME/.syriac-occasion-production-v1"
held="$root/tools/occasion-production/held-deploy-check.mjs"
check="$root/tools/occasion-production/closed-deploy-check.mjs"
receipt="$state/closed-host-deploy-v1"
stop(){ echo "STOP: $*" >&2; exit 1; }
trap 'echo "STOP: closed deployment incomplete. Preserve resources and inspect before retrying." >&2' ERR
[[ $# -eq 0 && -f "$state/project-number" && -f "$state/authority-spki" &&
   -f "$state/held-service-url" && -f "$state/runtime-config-v1.sha256" ]] || stop 'Production receipts required.'
[[ "$(cat "$state/project-number")" == "$number" && "$(gcloud projects describe "$project" --format='value(projectNumber)')" == "$number" ]] || stop 'Production project refused.'
node "$held" pin < "$state/authority-spki"
mkdir "$state/closed-deploy.lock" || stop 'Deployment lock exists.'
stage=''
trap 'unset token; if [[ -n "$stage" ]]; then rm -rf -- "$stage"; fi; rmdir "$state/closed-deploy.lock"' EXIT
for item in syriac-occasion-runtime:106981370180677340134 syriac-occasion-builder:115632079206333635337 syriac-occasion-play-read:107253850214374860027 syriac-occasion-play-ack:111050060540464393672; do
  [[ "$(gcloud iam service-accounts describe "${item%:*}@$project.iam.gserviceaccount.com" --project="$project" --format='value(uniqueId)')" == "${item#*:}" ]] || stop 'Production service account changed.'
done
gcloud secrets describe "$secret" --project="$project" --format=json | node "$held" metadata
gcloud secrets versions list "$secret" --project="$project" --format=json | node "$held" versions
gcloud secrets versions access 1 --secret="$secret" --project="$project" |
  node tools/occasion-production/authority-identity.mjs public | node "$held" pin
node tools/occasion-production/runtime-config.mjs verify "$state/runtime-config-v1.sha256"
project_policy(){ gcloud projects get-iam-policy "$project" --format=json | node "$held" project-policy; }
secret_policy(){ gcloud secrets get-iam-policy "$1" --project="$project" --format=json | node "$held" secret-policy; }
private_policy(){ gcloud run services get-iam-policy "$service" --project="$project" --region="$region" --format=json | node "$check" private-policy; }
describe(){ gcloud run services describe "$service" --project="$project" --region="$region" --format=json; }
[[ "$(project_policy)" == PRESENT && "$(secret_policy "$secret")" == PRESENT ]] || stop 'Existing dedicated roles changed.'
private_policy
for route in probe closed batch; do
  [[ "$(curl -sS -o /dev/null -w '%{http_code}' --max-time 20 -X POST -H 'Content-Type: application/json' -d '{}' "$worker/$route")" == 401 ]] || stop 'Closed production Worker not confirmed.'
done
url="$(cat "$state/held-service-url")"
# Never use an identity token against an unverified URL.
current="$(describe)"
if [[ -f "$receipt" ]]; then
  [[ "$(cat "$receipt")" == "$revision" ]] || stop 'Deployment receipt changed.'
  [[ "$(printf '%s' "$current" | node "$check" service)" == "$url" ]] || stop 'Recorded closed revision not ready; inspect before retry.'
  [[ "$(secret_policy "$runtime_secret")" == PRESENT ]] || stop 'Runtime grant missing.'
else
  baseline="$(printf '%s' "$current" | node "$check" baseline)"
  [[ "${baseline% *}" == "$url" ]] || stop 'Held URL changed.'
  old_revision="${baseline##* }"
  revisions="$(gcloud run revisions list --service="$service" --project="$project" --region="$region" --format='value(metadata.name)')"
  if grep -Fxq "$revision" <<< "$revisions"; then stop 'Unrecorded closed revision exists.'; fi
  runtime_role="$(secret_policy "$runtime_secret")"
  echo 'Update the existing PRIVATE production Cloud Run service; preserve its prior revision.'
  echo 'Grant the runtime secretAccessor on the single new runtime secret if absent.'
  echo 'Checkout and downloads remain closed. No Play permission, no R2 write, no real entitlement. Cloud usage may incur charges.'
  read -r -p 'Type DEPLOY CLOSED PRODUCTION HOST to continue: ' answer
  [[ "$answer" == 'DEPLOY CLOSED PRODUCTION HOST' ]] || stop 'Cancelled.'
  [[ "$(describe | node "$check" baseline)" == "$baseline" && "$(secret_policy "$runtime_secret")" == "$runtime_role" &&
     "$(project_policy)" == PRESENT && "$(secret_policy "$secret")" == PRESENT ]] || stop 'Baseline changed.'
  private_policy
  # Persist intent before any cloud mutation. If interrupted and the new
  # revision is not confirmed, do not repeat a partial deployment blindly.
  (set -o noclobber; printf '%s\n' "$revision" > "$receipt")
  if [[ "$runtime_role" == ABSENT ]]; then
    gcloud secrets add-iam-policy-binding "$runtime_secret" --project="$project" --member="serviceAccount:$runtime" --role=roles/secretmanager.secretAccessor --condition=None --quiet >/dev/null
  fi
  [[ "$(secret_policy "$runtime_secret")" == PRESENT ]] || stop 'Scoped runtime grant not confirmed.'
  stage="$(mktemp -d)"
  mkdir -p "$stage/tools/occasion-production" "$stage/services/occasion-commerce"
  for f in deployment-identity.mjs held-wire.mjs held-client.mjs held-host.mjs authority-identity.mjs closed-wire.mjs closed-host.mjs runtime-config.mjs rpc-contract.mjs rpc-vocabulary.mjs r2-reader.mjs; do
    cp "tools/occasion-production/$f" "$stage/tools/occasion-production/$f"
  done
  for f in services/occasion-commerce/*.mjs; do
    [[ "$f" == *.test.mjs ]] || cp "$f" "$stage/services/occasion-commerce/"
  done
  cp services/occasion-commerce/production-publisher-pin.json "$stage/services/occasion-commerce/"
  cp tools/occasion-production/Dockerfile.closed "$stage/Dockerfile"
  gcloud run deploy "$service" --project="$project" --region="$region" \
    --source="$stage" --service-account="$runtime" --build-service-account="projects/$project/serviceAccounts/$builder" \
    --revision-suffix=closed-v1 --no-allow-unauthenticated --invoker-iam-check --ingress=all \
    --min-instances=0 --max-instances=1 --cpu=1 --memory=512Mi --concurrency=2 --timeout=60 --port=8080 --execution-environment=gen2 \
    --set-env-vars=PRODUCTION_PHASE=PRODUCTION_LEDGER_V1 \
    --set-secrets="/run/secrets/occasion-authority/config.json=$secret:1,/run/secrets/occasion-runtime/config.json=$runtime_secret:1" --quiet
  [[ "$(describe | node "$check" service)" == "$url" ]] || stop 'Closed service identity differs.'
  revisions="$(gcloud run revisions list --service="$service" --project="$project" --region="$region" --format='value(metadata.name)')"
  grep -Fxq "$old_revision" <<< "$revisions" || stop 'Prior revision not confirmed retained.'
fi
[[ "$(project_policy)" == PRESENT && "$(secret_policy "$secret")" == PRESENT && "$(secret_policy "$runtime_secret")" == PRESENT ]] || stop 'Dedicated roles changed.'
private_policy
code="$(curl -sS --max-time 30 -o /dev/null -w '%{http_code}' "$url/health")"
[[ "$code" == 401 || "$code" == 403 ]] || stop 'Anonymous service access not refused.'
token="$(gcloud auth print-identity-token)"
[[ "$token" =~ ^[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+$ ]] || stop 'Operator token refused.'
health="$(printf 'header = "Authorization: Bearer %s"\n' "$token" | curl --config - -fsS --max-time 60 "$url/health")"
printf '%s' "$health" | node "$check" health
for route in /v1/catalog /v1/purchase/challenge /v1/download; do
  code="$(printf 'header = "Authorization: Bearer %s"\n' "$token" | curl --config - -sS -o /dev/null -w '%{http_code}' --max-time 30 -X POST -H 'Content-Type: application/json' -d '{}' "$url$route")"
  [[ "$code" == 403 ]] || stop 'Held commerce route not refused.'
done
unset token
echo "PRODUCTION_HOST=$url"
printf '%s\n' "$health"
echo 'PRODUCTION CLOSED HOST READY / GATE CLOSED / RUNTIME R2 READ VERIFIED / AUTHORITY VERIFIED'
echo 'PRIVATE CLOUD RUN / DOWNLOAD AND CHECKOUT CLOSED / NO PLAY WRITE / NO REAL ENTITLEMENT'
