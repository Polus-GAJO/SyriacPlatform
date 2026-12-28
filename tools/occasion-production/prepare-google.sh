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
mode="${1:-create}"
[[ "$mode" == create || "$mode" == recover-authority ]] || stop 'Unknown operation.'
[[ "$#" -le 1 ]] || stop 'Unexpected arguments.'
recover=false
[[ "$mode" != recover-authority ]] || recover=true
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
if $recover; then
  # The operator reported successful creation in this exact project, but the
  # original text-formatted version inventory guard stopped before pinning.
  [[ -f "$state/project-number" && "${number:-}" == 879756913301 ]] ||
    stop 'Recovery limited to the reported production project and its local receipt.'
  echo 'Recover the already-created production authority version 1. READ ONLY in Google Cloud.'
else
  echo 'Known Google test project verified. Create/configure only the independent production project.'
  echo 'Uses the existing billing account; cloud usage may incur charges. No deployment, IAM role grant or Play write.'
  read -r -p 'Type CREATE PRODUCTION GOOGLE to continue: ' answer
  [[ "$answer" == 'CREATE PRODUCTION GOOGLE' ]] || stop 'Cancelled.'
fi
if [[ ! -f "$state/project-number" ]]; then
  ! $recover || stop 'Recovery cannot create a project.'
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
  ! $recover || stop 'Recovery cannot modify billing.'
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
  ! $recover || stop 'Recovery cannot enable APIs.'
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
    ! $recover || stop 'Recovery cannot create a service account.'
    gcloud iam service-accounts create "$id" --project="$project" --display-name="$id" --quiet
  fi
  actual="$(gcloud iam service-accounts describe "$email" --project="$project" --format='value(email)')"
  [[ "$actual" == "$email" ]] || stop 'Service account identity refused.'
  subject="$(gcloud iam service-accounts describe "$email" --project="$project" --format='value(uniqueId)')"
  [[ "$subject" =~ ^[0-9]+$ ]] || stop 'Service account subject refused.'
  if $recover; then
    case "$id" in
      syriac-occasion-runtime) expected=106981370180677340134 ;;
      syriac-occasion-builder) expected=115632079206333635337 ;;
      syriac-occasion-play-read) expected=107253850214374860027 ;;
      syriac-occasion-play-ack) expected=111050060540464393672 ;;
      *) stop 'Unexpected production service identity.' ;;
    esac
    [[ "$subject" == "$expected" ]] || stop 'Reported production service identity changed.'
  fi
  echo "SERVICE_ACCOUNT=$email / SUBJECT=$subject"
done
# Separate runtime authority, never the author's offline publisher. No private
# key is printed or stored in the repository; only Secret Manager receives it.
if ! $recover; then
  secrets="$(gcloud secrets list --project="$project" --format='value(name)')"
  if ! grep -Fxq "$secret" <<< "$secrets" && ! grep -Fxq "projects/$number/secrets/$secret" <<< "$secrets" &&
     ! grep -Fxq "projects/$project/secrets/$secret" <<< "$secrets"; then
    [[ ! -f "$state/authority-spki" ]] || stop 'Previously recorded authority secret missing.'
    node tools/occasion-production/authority-identity.mjs generate |
      gcloud secrets create "$secret" --project="$project" --replication-policy=user-managed --locations="$region" --data-file=- --quiet >/dev/null
  else
    [[ -f "$state/authority-spki" ]] || stop 'Unrecorded authority secret exists; review without rotating or adopting.'
  fi
fi
verify_versions(){
  gcloud secrets versions list "$secret" --project="$project" --format=json |
    node tools/occasion-production/authority-identity.mjs check-versions "$number"
}
gcloud secrets describe "$secret" --project="$project" --format=json |
  node tools/occasion-production/authority-identity.mjs check-metadata "$number"
verify_versions || stop 'Authority secret version inventory differs; no rotation or adoption.'
if $recover && [[ ! -f "$state/authority-spki" ]]; then
  read -r -p 'Type VERIFY EXISTING AUTHORITY to record the public pin: ' answer
  [[ "$answer" == 'VERIFY EXISTING AUTHORITY' ]] || stop 'Cancelled.'
  verify_versions || stop 'Authority inventory changed.'
fi
public="$(gcloud secrets versions access 1 --secret="$secret" --project="$project" |
  node tools/occasion-production/authority-identity.mjs public)"
[[ "$public" =~ PRODUCTION_AUTHORITY_SPKI_SHA256=[a-f0-9]{64}$ ]] || stop 'Authority public readback refused.'
verify_versions || stop 'Authority inventory changed after readback.'
if [[ -f "$state/authority-spki" ]]; then
  [[ "$public" == "$(cat "$state/authority-spki")" ]] || stop 'Authority identity changed.'
else
  printf '%s\n' "$public" > "$state/authority-spki"
fi
printf '%s\n' "$public"
echo 'PRODUCTION GOOGLE RESOURCES READY / NO SERVICE DEPLOYED / NO PLAY WRITE'
echo 'AUTHORITY SECRET VERSION 1 VERIFIED / NO PRIVATE KEY PRINTED / NO IAM ROLE GRANTS'
if $recover; then echo 'EXISTING AUTHORITY RECOVERED / READ ONLY CLOUD / NO NEW KEY'; fi
echo 'STOP: wait for reviewed production bindings and deployment.'
