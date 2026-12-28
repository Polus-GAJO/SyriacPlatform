#!/usr/bin/env bash
# New private Cloud Run held service only. No real commerce, Play permissions
# or service-account key files. Two explicit least-scope IAM grants.
set -euo pipefail
umask 077
cd "$(dirname "${BASH_SOURCE[0]}")/../.."
root="$PWD"
check="$root/tools/occasion-production/held-deploy-check.mjs"
project=syriacplatform-commerce-prod
number=879756913301
region=europe-west1
service=syriac-occasion-production
runtime="syriac-occasion-runtime@$project.iam.gserviceaccount.com"
builder="syriac-occasion-builder@$project.iam.gserviceaccount.com"
secret=syriac-occasion-production-authority-v1
worker=https://syriac-occasion-production-bridge.poles-gajuo.workers.dev/probe
state="$HOME/.syriac-occasion-production-v1"
stop(){ echo "STOP: $*" >&2; exit 1; }
trap 'echo "STOP: held deployment incomplete. Preserve resources and read back before retrying." >&2' ERR
[[ $# -eq 0 && -f "$state/project-number" && -f "$state/authority-spki" ]] || stop 'Production bootstrap receipt required.'
[[ "$(cat "$state/project-number")" == "$number" && "$(gcloud projects describe "$project" --format='value(projectNumber)')" == "$number" ]] ||
  stop 'Production project identity changed.'
node "$check" pin < "$state/authority-spki"
mkdir "$state/held-deploy.lock" || stop 'Deployment lock exists.'
stage=''
trap 'if [[ -n "$stage" ]]; then rm -rf -- "$stage"; fi; rmdir "$state/held-deploy.lock"' EXIT
for item in syriac-occasion-runtime:106981370180677340134 syriac-occasion-builder:115632079206333635337 syriac-occasion-play-read:107253850214374860027 syriac-occasion-play-ack:111050060540464393672; do
  email="${item%:*}@$project.iam.gserviceaccount.com"
  [[ "$(gcloud iam service-accounts describe "$email" --project="$project" --format='value(uniqueId)')" == "${item#*:}" ]] ||
    stop 'Production service account changed.'
done
gcloud secrets describe "$secret" --project="$project" --format=json | node "$check" metadata
gcloud secrets versions list "$secret" --project="$project" --format=json | node "$check" versions
gcloud secrets versions access 1 --secret="$secret" --project="$project" |
  node tools/occasion-production/authority-identity.mjs public | node "$check" pin
[[ "$(curl -sS -o /dev/null -w '%{http_code}' --max-time 20 -X POST -H 'Content-Type: application/json' -d '{}' "$worker")" == 401 ]] ||
  stop 'Production held Worker anonymous refusal not confirmed.'
services="$(gcloud run services list --project="$project" --region="$region" --format='value(metadata.name)')"
if grep -Fxq "$service" <<< "$services"; then
  [[ -f "$state/held-service-url" ]] || stop 'Unrecorded Cloud Run service exists; review without redeployment.'
  url="$(gcloud run services describe "$service" --project="$project" --region="$region" --format=json | node "$check" service)"
  [[ "$url" == "$(cat "$state/held-service-url")" ]] || stop 'Held service URL changed.'
  verify_only=true
else
  [[ ! -f "$state/held-service-url" ]] || stop 'Recorded held service is missing.'
  verify_only=false
fi
project_policy(){ gcloud projects get-iam-policy "$project" --format=json | node "$check" project-policy; }
secret_policy(){ gcloud secrets get-iam-policy "$secret" --project="$project" --format=json | node "$check" secret-policy; }
builder_role="$(project_policy)"
runtime_role="$(secret_policy)"
if ! $verify_only; then
  echo 'Create new private held Cloud Run service (zero minimum instances, maximum one).'
  echo 'Grant builder roles/run.builder on production project; grant runtime secretAccessor on the single production authority secret.'
  echo 'No Play permissions, no account keys, no public invoker, no content or checkout. Cloud usage may incur charges.'
  read -r -p 'Type DEPLOY HELD PRODUCTION HOST to continue: ' answer
  [[ "$answer" == 'DEPLOY HELD PRODUCTION HOST' ]] || stop 'Cancelled.'
  [[ "$(gcloud projects describe "$project" --format='value(projectNumber)')" == "$number" ]] || stop 'Project changed.'
  [[ "$(project_policy)" == "$builder_role" && "$(secret_policy)" == "$runtime_role" ]] || stop 'IAM inventory changed.'
  services="$(gcloud run services list --project="$project" --region="$region" --format='value(metadata.name)')"
  if grep -Fxq "$service" <<< "$services"; then stop 'Service inventory changed.'; fi
  if [[ "$builder_role" == ABSENT ]]; then
    gcloud projects add-iam-policy-binding "$project" --member="serviceAccount:$builder" --role=roles/run.builder --condition=None --quiet >/dev/null
  fi
  if [[ "$runtime_role" == ABSENT ]]; then
    gcloud secrets add-iam-policy-binding "$secret" --project="$project" --member="serviceAccount:$runtime" --role=roles/secretmanager.secretAccessor --condition=None --quiet >/dev/null
  fi
  [[ "$(project_policy)" == PRESENT && "$(secret_policy)" == PRESENT ]] || stop 'Dedicated grants not confirmed.'
  stage="$(mktemp -d)"
  mkdir -p "$stage/tools/occasion-production" "$stage/services/occasion-commerce"
  for f in deployment-identity.mjs held-wire.mjs held-client.mjs held-host.mjs authority-identity.mjs; do
    cp "tools/occasion-production/$f" "$stage/tools/occasion-production/$f"
  done
  # Only source modules and the public publisher pin; no author content,
  # archives, credentials, local receipts, test fixtures or Git metadata.
  for f in services/occasion-commerce/*.mjs; do
    [[ "$f" == *.test.mjs ]] || cp "$f" "$stage/services/occasion-commerce/"
  done
  cp services/occasion-commerce/production-publisher-pin.json "$stage/services/occasion-commerce/"
  cp tools/occasion-production/Dockerfile.held "$stage/Dockerfile"
  gcloud run deploy "$service" --project="$project" --region="$region" \
    --source="$stage" --service-account="$runtime" --build-service-account="projects/$project/serviceAccounts/$builder" \
    --no-allow-unauthenticated --invoker-iam-check --ingress=all --min-instances=0 --max-instances=1 --cpu=1 --memory=512Mi \
    --concurrency=2 --timeout=60 --port=8080 --execution-environment=gen2 \
    --set-env-vars=PRODUCTION_PHASE=HELD_V1 \
    --set-secrets="/run/secrets/occasion-authority/config.json=$secret:1" --quiet
  url="$(gcloud run services describe "$service" --project="$project" --region="$region" --format=json | node "$check" service)"
  # Record verified service identity before network proof, so a transient
  # connectivity failure can be retried read-only instead of redeploying.
  printf '%s\n' "$url" > "$state/held-service-url"
fi
[[ "$(project_policy)" == PRESENT && "$(secret_policy)" == PRESENT ]] || stop 'Dedicated IAM grants changed.'
# Anonymous access must be refused before using the operator's in-memory identity.
code="$(curl -sS --max-time 30 -o /dev/null -w '%{http_code}' "$url/health")"
[[ "$code" == 401 || "$code" == 403 ]] || stop 'Anonymous Cloud Run access not refused.'
token="$(gcloud auth print-identity-token)"
[[ "$token" =~ ^[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+$ ]] || stop 'Operator identity token refused.'
# Supply token via stdin config, not a command-line header or printed output.
health="$(printf 'header = "Authorization: Bearer %s"\n' "$token" | curl --config - -fsS --max-time 60 "$url/health")"
printf '%s' "$health" | node "$check" health
code="$(printf 'header = "Authorization: Bearer %s"\n' "$token" | curl --config - -sS -o /dev/null -w '%{http_code}' --max-time 30 -X POST -H 'Content-Type: application/json' -d '{}' "$url/v1/purchase/challenge")"
unset token
[[ "$code" == 403 ]] || stop 'Held checkout refusal not confirmed.'
printf '%s\n' "$url" > "$state/held-service-url"
echo "PRODUCTION_HOST=$url"
printf '%s\n' "$health"
echo 'PRODUCTION HELD HOST READY / D1 IDENTITY VERIFIED / R2 EMPTY / AUTHORITY VERIFIED'
echo 'PRIVATE CLOUD RUN / CHECKOUT CLOSED / NO PLAY WRITE / NO REAL ENTITLEMENT'
