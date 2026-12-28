#!/usr/bin/env bash
# Creates separate production resources only. Never change the default project,
# deploy a service, grant roles, create JSON service-account keys or touch Play.
set -euo pipefail
umask 077
cd "$(dirname "${BASH_SOURCE[0]}")/../.."
stop(){ printf 'STOP: %s\n' "$*" >&2; exit 1; }
trap 'echo "STOP: provisioning did not complete; preserve state and review before retrying." >&2' ERR
test_project=syriacplatform-commerce-test
project=syriacplatform-commerce-prod
display='SyriacPlatform Commerce Prod'
region=europe-west1
secret=syriac-occasion-production-authority-v1
state="$HOME/.syriac-occasion-production-v1"
mkdir -p "$state"
mkdir "$state/lock" || stop 'Another provisioning run or interrupted lock exists.'
trap 'rmdir "$state/lock"' EXIT
command -v node >/dev/null
command -v gcloud >/dev/null
[[ "$(gcloud projects describe "$test_project" --format='value(projectNumber)')" == 686953482788 ]] ||
  stop 'Known test project identity changed.'
billing="$(gcloud billing projects describe "$test_project" --format=json | node -e '
let v=JSON.parse(require("fs").readFileSync(0,"utf8"));
if(v.billingEnabled!==true||!/^billingAccounts\/[A-Z0-9]{6}-[A-Z0-9]{6}-[A-Z0-9]{6}$/.test(v.billingAccountName))process.exit(1);
console.log(v.billingAccountName.slice("billingAccounts/".length));')"
identity(){
  gcloud projects describe "$project" --format=json | node -e '
let v=JSON.parse(require("fs").readFileSync(0,"utf8"));
if(v.projectId!=="syriacplatform-commerce-prod"||v.name!=="SyriacPlatform Commerce Prod"||
  v.labels?.environment!=="production"||v.labels?.purpose!=="occasions"||
  v.lifecycleState!=="ACTIVE"||!/^[0-9]+$/.test(String(v.projectNumber))||
  String(v.projectNumber)==="686953482788")process.exit(1);
console.log(v.projectNumber);'
}
existing="$(gcloud projects list --filter="projectId=$project" --format='value(projectId)')"
if [[ -f "$state/project-number" ]]; then
  [[ "$existing" == "$project" ]] || stop 'Recorded production project is not accessible.'
  number="$(identity)"
  [[ "$number" == "$(cat "$state/project-number")" ]] || stop 'Production project identity changed.'
else
  [[ -z "$existing" ]] || stop 'Unrecorded project exists; do not adopt it.'
fi
echo 'Known Google test project verified. Create/configure only the independent production project.'
echo 'Uses the existing billing account; cloud usage may incur charges. No deployment, IAM role grant or Play write.'
read -r -p 'Type CREATE PRODUCTION GOOGLE to continue: ' answer
[[ "$answer" == 'CREATE PRODUCTION GOOGLE' ]] || stop 'Cancelled.'
if [[ ! -f "$state/project-number" ]]; then
  [[ -z "$(gcloud projects list --filter="projectId=$project" --format='value(projectId)')" ]] ||
    stop 'Project inventory changed.'
  gcloud projects create "$project" --name="$display" --labels=environment=production,purpose=occasions --quiet
  number="$(identity)"
  printf '%s\n' "$number" > "$state/project-number"
fi
echo "PRODUCTION_GOOGLE_PROJECT=$project"
echo "PRODUCTION_GOOGLE_PROJECT_NUMBER=$number"
[[ "$(identity)" == "$number" ]] || stop 'Production project identity changed.'
current_billing(){
  gcloud billing projects describe "$project" --format=json | node -e '
let v=JSON.parse(require("fs").readFileSync(0,"utf8"));
if(v.billingEnabled===false&&!v.billingAccountName){console.log("UNLINKED");}
else if(v.billingEnabled===true&&/^billingAccounts\/[A-Z0-9]{6}-[A-Z0-9]{6}-[A-Z0-9]{6}$/.test(v.billingAccountName))console.log(v.billingAccountName.slice(16));
else process.exit(1);'
}
linked="$(current_billing)"
if [[ "$linked" == UNLINKED ]]; then
  gcloud billing projects link "$project" --billing-account="$billing" --quiet >/dev/null
else
  [[ "$linked" == "$billing" ]] || stop 'Production billing account differs; do not change it.'
fi
[[ "$(current_billing)" == "$billing" ]] || stop 'Billing link not confirmed.'
apis=(run.googleapis.com cloudbuild.googleapis.com artifactregistry.googleapis.com secretmanager.googleapis.com iam.googleapis.com iamcredentials.googleapis.com playintegrity.googleapis.com androidpublisher.googleapis.com)
enabled="$(gcloud services list --enabled --project="$project" --format='value(config.name)')"
missing=()
for api in "${apis[@]}"; do
  if ! grep -Fxq "$api" <<< "$enabled"; then missing+=("$api"); fi
done
if (( ${#missing[@]} )); then
  gcloud services enable "${missing[@]}" --project="$project" --quiet
fi
enabled="$(gcloud services list --enabled --project="$project" --format='value(config.name)')"
for api in "${apis[@]}"; do
  grep -Fxq "$api" <<< "$enabled" || stop "API not confirmed: $api"
done
for id in syriac-occasion-runtime syriac-occasion-builder syriac-occasion-play-read syriac-occasion-play-ack; do
  email="$id@$project.iam.gserviceaccount.com"
  accounts="$(gcloud iam service-accounts list --project="$project" --format='value(email)')"
  if ! grep -Fxq "$email" <<< "$accounts"; then
    gcloud iam service-accounts create "$id" --project="$project" --display-name="$id" --quiet
  fi
  actual="$(gcloud iam service-accounts describe "$email" --project="$project" --format='value(email)')"
  [[ "$actual" == "$email" ]] || stop 'Service account identity refused.'
  subject="$(gcloud iam service-accounts describe "$email" --project="$project" --format='value(uniqueId)')"
  [[ "$subject" =~ ^[0-9]+$ ]] || stop 'Service account subject refused.'
  echo "SERVICE_ACCOUNT=$email / SUBJECT=$subject"
done
# Separate runtime authority, never the author's offline publisher. No private
# key is printed or stored in the repository; only Secret Manager receives it.
secrets="$(gcloud secrets list --project="$project" --format='value(name)')"
if ! grep -Fxq "$secret" <<< "$secrets" && ! grep -Fxq "projects/$number/secrets/$secret" <<< "$secrets"; then
  [[ ! -f "$state/authority-spki" ]] || stop 'Previously recorded authority secret missing.'
  node tools/occasion-production/authority-identity.mjs generate |
    gcloud secrets create "$secret" --project="$project" --replication-policy=user-managed --locations="$region" --data-file=- --quiet >/dev/null
else
  [[ -f "$state/authority-spki" ]] || stop 'Unrecorded authority secret exists; review without rotating or adopting.'
fi
versions="$(gcloud secrets versions list "$secret" --project="$project" --format='value(name,state)')"
[[ "$versions" == $'1\tENABLED' || "$versions" == "projects/$number/secrets/$secret/versions/1"$'\tENABLED' ]] ||
  stop 'Authority secret version inventory differs; no rotation or adoption.'
public="$(gcloud secrets versions access 1 --secret="$secret" --project="$project" |
  node tools/occasion-production/authority-identity.mjs public)"
[[ "$public" =~ PRODUCTION_AUTHORITY_SPKI_SHA256=[a-f0-9]{64}$ ]] || stop 'Authority public readback refused.'
if [[ -f "$state/authority-spki" ]]; then
  [[ "$public" == "$(cat "$state/authority-spki")" ]] || stop 'Authority identity changed.'
else
  printf '%s\n' "$public" > "$state/authority-spki"
fi
printf '%s\n' "$public"
echo 'PRODUCTION GOOGLE RESOURCES READY / NO SERVICE DEPLOYED / NO PLAY WRITE'
echo 'AUTHORITY SECRET VERSION 1 VERIFIED / NO PRIVATE KEY PRINTED / NO IAM ROLE GRANTS'
echo 'STOP: wait for reviewed production bindings and deployment.'
