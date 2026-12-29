#!/usr/bin/env bash
# Temporary direct tester ingress only. No new IAM grants, key files, Play
# writes, content, commerce or changes to the existing private production host.
set -euo pipefail
set +x
umask 077
cd "$(dirname "${BASH_SOURCE[0]}")/../.."
root="$PWD"
project=syriacplatform-commerce-prod
number=879756913301
region=europe-west1
service=syriac-occasion-integrity-internal
runtime="syriac-occasion-play-read@$project.iam.gserviceaccount.com"
builder="syriac-occasion-builder@$project.iam.gserviceaccount.com"
check="$root/tools/occasion-production/internal-integrity-deploy-check.mjs"
state="$HOME/.syriac-occasion-integrity-direct-v3"
stop(){ echo "STOP: $*" >&2; exit 1; }
describe(){ gcloud run services describe "$service" --project="$project" --region="$region" --format=json; }
services(){ gcloud run services list --project="$project" --region="$region" --format='value(metadata.name)'; }
project_check(){
  [[ "$(gcloud projects describe "$project" --format='value(projectNumber)')" == "$number" ]] || stop 'Project identity refused.'
}
private_baseline(){
  gcloud run services get-iam-policy syriac-occasion-production --project="$project" --region="$region" --format=json | node "$check" private-policy || return 1
  gcloud run services describe syriac-occasion-production --project="$project" --region="$region" --format=json | node "$check" private-baseline
}
accounts(){
  [[ "$(gcloud iam service-accounts describe "$runtime" --project="$project" --format='value(uniqueId)')" == 107253850214374860027 ]] || stop 'Play read account differs.'
  [[ "$(gcloud iam service-accounts describe "$builder" --project="$project" --format='value(uniqueId)')" == 115632079206333635337 ]] || stop 'Builder account differs.'
  gcloud projects get-iam-policy "$project" --format=json | node "$check" project-policy
  gcloud iam service-accounts get-iam-policy "$runtime" --project="$project" --format=json | node "$check" empty-policy
}
cleanup(){
  # Delete only the temporary service with the unique recorded label AND UID.
  # Never delete on ambiguous list/identity/error or touch the private service.
  local inventory id recorded run
  inventory="$(services)" || return 1
  if ! grep -Fxq "$service" <<< "$inventory"; then echo 'TEMPORARY VERIFICATION SERVICE ABSENT'; return 0; fi
  [[ -f "$state/run" && -f "$state/uid" && ! -L "$state/run" && ! -L "$state/uid" ]] || return 1
  run="$(cat "$state/run")"; recorded="$(cat "$state/uid")"
  [[ -n "$recorded" ]] || return 1
  id="$(describe | node "$check" owned "$run" "$recorded")" || return 1
  [[ "$id" == "$recorded" ]] || return 1
  if ! gcloud run services delete "$service" --project="$project" --region="$region" --quiet >/dev/null; then
    # Close public ingress if deletion failed, only if the same service exists.
    id="$(describe | node "$check" owned "$run" "$recorded")" || return 1
    [[ "$id" == "$recorded" ]] || return 1
    gcloud run services update "$service" --project="$project" --region="$region" --invoker-iam-check --quiet >/dev/null || return 1
    echo 'STOP: Temporary service deletion failed; IAM invoker check restored. Clean up explicitly.' >&2
    return 1
  fi
  inventory="$(services)" || return 1
  if grep -Fxq "$service" <<< "$inventory"; then return 1; fi
  [[ ! -f "$state/private-baseline" || "$(private_baseline)" == "$(cat "$state/private-baseline")" ]] || return 1
  echo 'TEMPORARY VERIFICATION SERVICE REMOVED / PRIVATE PRODUCTION HOST UNCHANGED'
}
project_check
if [[ $# -eq 1 && "$1" == --close ]]; then
  [[ -d "$state" && ! -L "$state" ]] || stop 'No recorded temporary run.'
  read -r -p 'Type CLOSE MADDONO INTEGRITY TEST to remove only the recorded temporary service: ' answer
  [[ "$answer" == 'CLOSE MADDONO INTEGRITY TEST' ]] || stop 'Cancelled.'
  cleanup || stop 'Cleanup not verified; preserve receipt.'
  exit
fi
[[ $# -eq 0 ]] || stop 'Unexpected arguments.'
[[ "$(cat "$HOME/.syriac-occasion-production-v1/project-number")" == "$number" ]] || stop 'Production bootstrap receipt missing.'
[[ "$(git status --porcelain --untracked-files=no)" == '' ]] || stop 'Tracked source changes.'
git merge-base --is-ancestor ed9346ec7430e419107d97d469f54e4d9ec9441e HEAD || stop 'Missing accepted V3 signing receipt.'
# These exact live handler sources were reviewed with V3; no unrelated changes.
for f in internal-app-integrity-host.mjs internal-app-integrity-check.mjs play-integrity-transport.mjs; do
  git diff --quiet ed9346ec7430e419107d97d469f54e4d9ec9441e HEAD -- "services/occasion-commerce/$f" || stop 'Reviewed handler source changed.'
done
inventory="$(services)"
if grep -Fxq "$service" <<< "$inventory"; then stop 'Temporary service already exists; do not overwrite.'; fi
[[ ! -e "$state" ]] || stop 'Prior run receipt exists; preserve and review before another attempt.'
accounts
baseline="$(private_baseline)"
enabled="$(gcloud services list --enabled --project="$project" --format='value(config.name)')"
for api in run.googleapis.com cloudbuild.googleapis.com artifactregistry.googleapis.com playintegrity.googleapis.com; do
  grep -Fxq "$api" <<< "$enabled" || stop 'Required existing API not enabled.'
done
node --test services/occasion-commerce/internal-app-integrity-host.test.mjs services/occasion-commerce/internal-app-integrity-check.test.mjs tools/occasion-production-internal-integrity-deployment.test.mjs
echo 'Create one temporary HTTPS verification service. Public network ingress only for this isolated service; random expiring bearer required. Existing private host remains private.'
echo 'One tester code, one verification attempt; service removed after pressing Enter or after 15 minutes. Cloud build, storage and execution charges may apply. No new IAM grants or Play writes.'
read -r -p 'Type START MADDONO INTEGRITY TEST to continue: ' answer
[[ "$answer" == 'START MADDONO INTEGRITY TEST' ]] || stop 'Cancelled.'
project_check
accounts
[[ "$(private_baseline)" == "$baseline" ]] || stop 'Private baseline changed.'
inventory="$(services)"
if grep -Fxq "$service" <<< "$inventory"; then stop 'Service appeared; no deployment.'; fi
mkdir "$state" || stop 'Run receipt already exists.'
run="$(node -e 'console.log(require("node:crypto").randomBytes(12).toString("hex"))')"
# Cloud Run service name + revision suffix must be <= 63 characters.
# The 24-character random label also acts as cleanup ownership marker.
printf '%s\n' "$run" > "$state/run"
printf '%s\n' "$baseline" > "$state/private-baseline"
stage="$(mktemp -d)"
on_exit(){
  local result=$?
  trap - EXIT
  unset operator || true
  rm -rf -- "$stage"
  if ! cleanup; then echo 'STOP: Temporary cleanup not verified. Preserve receipt; run --close only after review.' >&2; result=1; fi
  exit "$result"
}
trap on_exit EXIT
trap 'exit 130' INT TERM
mkdir -p "$stage/services/occasion-commerce"
for f in internal-app-integrity-host.mjs internal-app-integrity-check.mjs play-integrity-transport.mjs; do
  git show "HEAD:services/occasion-commerce/$f" > "$stage/services/occasion-commerce/$f"
done
git show HEAD:tools/occasion-production/Dockerfile.internal-integrity > "$stage/Dockerfile"
operator="$(node -e 'console.log(require("node:crypto").randomBytes(32).toString("hex"))')"
hash="$(printf '%s' "$operator" | sha256sum | cut -d' ' -f1)"
expires="$(node -e 'console.log(Date.now()+45*60*1000)')"
# First deploy private. No developer or operator secret is uploaded, only digest.
gcloud run deploy "$service" --project="$project" --region="$region" --source="$stage" \
  --service-account="$runtime" --build-service-account="projects/$project/serviceAccounts/$builder" \
  --revision-suffix="$run" --labels="integrity-run=$run" --invoker-iam-check --no-allow-unauthenticated --ingress=all \
  --min-instances=0 --max-instances=1 --max=1 --cpu=1 --memory=512Mi --concurrency=1 --timeout=60 --port=8080 --execution-environment=gen2 \
  --set-env-vars="INTERNAL_OPERATOR_SHA256=$hash,INTERNAL_OPERATOR_EXPIRES_AT=$expires" --quiet
# Record ownership before enabling public network ingress; then verify the
# exact private definition and current IAM policy.
uid="$(describe | node "$check" owned "$run")"
printf '%s\n' "$uid" > "$state/uid"
[[ "$(describe | node "$check" deployed "$run" "$hash" "$expires" private "$uid")" == "$uid" ]] || stop 'Private service readback differs.'
gcloud run services get-iam-policy "$service" --project="$project" --region="$region" --format=json | node "$check" private-policy
[[ "$(private_baseline)" == "$baseline" ]] || stop 'Private production baseline changed.'
# Allow the phone's one-use app bearer to reach ONLY the new service.
gcloud run services update "$service" --project="$project" --region="$region" --no-invoker-iam-check --quiet >/dev/null
[[ "$(describe | node "$check" deployed "$run" "$hash" "$expires" public "$uid")" == "$uid" ]] || stop 'Public verification service readback differs.'
gcloud run services get-iam-policy "$service" --project="$project" --region="$region" --format=json | node "$check" private-policy
[[ "$(private_baseline)" == "$baseline" ]] || stop 'Private production baseline changed.'
# Secret sent via stdin only. The helper checks anonymous refusal on the exact
# compiled origin; issues the tester code once; no Play request from Cloud Shell.
printf '%s' "$operator" | node "$check" issue
unset operator
echo 'Enter the private code on the phone, tap Verify installation ONCE, and record the screen. Do not send the code to chat.'
echo 'After result or failure, press Enter below to close the temporary service. Automatic cleanup after 15 minutes.'
read -r -t 900 answer || true
echo 'CLOSING TEMPORARY VERIFICATION SERVICE'
