#!/usr/bin/env bash
# Dedicated TEST project only. Never link billing, alter Play permissions,
# create service-account keys, or grant public Cloud Run invocation.
set -euo pipefail
PROJECT=syriacplatform-commerce-test
REGION=europe-west1
SERVICE=syriac-commerce-read-fixture
VERIFIER="syriac-commerce-verifier@$PROJECT.iam.gserviceaccount.com"
RUNTIME="syriac-commerce-runtime@$PROJECT.iam.gserviceaccount.com"
BUILDER="syriac-commerce-builder@$PROJECT.iam.gserviceaccount.com"
HERE="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
SOURCE="$(dirname -- "$HERE")"
OPERATOR="$(gcloud auth list --filter=status:ACTIVE --format='value(account)')"
[[ "$OPERATOR" =~ ^[^[:space:]@]+@[^[:space:]@]+$ && "$OPERATOR" != *.gserviceaccount.com ]] ||
  { echo 'STOP: select the human Cloud Shell operator account.'; exit 2; }
[[ "$(gcloud projects describe "$PROJECT" --format='value(projectId)')" == "$PROJECT" ]] ||
  { echo 'STOP: wrong project.'; exit 2; }
BILLING="$(gcloud billing projects describe "$PROJECT" --format='value(billingEnabled)')"
[[ "${BILLING,,}" == true ]] || { echo 'STOP: billing not enabled. No changes made.'; exit 2; }
[[ "$(gcloud iam service-accounts describe "$VERIFIER" --project="$PROJECT" --format='value(email)')" == "$VERIFIER" ]] ||
  { echo 'STOP: existing dedicated verifier missing.'; exit 2; }
# Detect obvious inherited public policy before creating a service.
private_policy() {
  python3 -c 'import sys,json
p=json.load(sys.stdin)
assert not any(m in ("allUsers","allAuthenticatedUsers") for b in p.get("bindings",[]) for m in b.get("members",[])), "STOP: public IAM binding found"'
}
gcloud projects get-iam-policy "$PROJECT" --format=json | private_policy
echo 'Billing enabled. Test project and existing verifier verified.'
echo 'Create only a private read-only Cloud Run service (European region europe-west1).'
echo 'Two dedicated Google service identities: runtime and build; no service-account keys.'
echo 'Cloud Build, Artifact Registry and Cloud Run use may incur charges.'
echo 'Zero minimum instances; one maximum instance configured (not a spending cap).'
read -r -p 'Type DEPLOY PRIVATE FIXTURE to continue: ' answer
[[ "$answer" == 'DEPLOY PRIVATE FIXTURE' ]] || { echo 'STOP: no changes made.'; exit 2; }

gcloud services enable run.googleapis.com cloudbuild.googleapis.com artifactregistry.googleapis.com \
  iamcredentials.googleapis.com --project="$PROJECT" --quiet
SERVICES="$(gcloud run services list --project="$PROJECT" --region="$REGION" --format='value(metadata.name)')"
if grep -Fxq "$SERVICE" <<<"$SERVICES"; then
  echo 'STOP: service already exists. Do not overwrite; inspect existing deployment.'
  exit 2
fi
ensure_account() {
  local id="$1" email="$2" label="$3" observed
  if ! observed="$(gcloud iam service-accounts describe "$email" --project="$PROJECT" --format='value(email)' 2>/dev/null)"; then
    gcloud iam service-accounts create "$id" --project="$PROJECT" --display-name="$label" --quiet
    observed="$(gcloud iam service-accounts describe "$email" --project="$PROJECT" --format='value(email)')"
  fi
  [[ "$observed" == "$email" ]]
}
ensure_account syriac-commerce-runtime "$RUNTIME" 'Syriac Commerce Read Fixture Runtime'
ensure_account syriac-commerce-builder "$BUILDER" 'Syriac Commerce Read Fixture Builder'
# Scope token creation to the pre-existing Play test verifier ONLY.
gcloud iam service-accounts add-iam-policy-binding "$VERIFIER" --project="$PROJECT" \
  --member="serviceAccount:$RUNTIME" --role=roles/iam.serviceAccountTokenCreator --condition=None --quiet
# The builder is distinct from runtime; it gets only the documented build role
# in this isolated project. Do not grant Editor/Owner or Play permissions.
gcloud projects add-iam-policy-binding "$PROJECT" --member="serviceAccount:$BUILDER" \
  --role=roles/run.builder --condition=None --quiet
for account in "$RUNTIME" "$BUILDER"; do
  gcloud iam service-accounts add-iam-policy-binding "$account" --project="$PROJECT" \
    --member="user:$OPERATOR" --role=roles/iam.serviceAccountUser --condition=None --quiet
done

# Minimal explicit source bundle; do not upload the git repo, local receipts,
# test data or user files to Cloud Build.
STAGE="$(mktemp -d)"
trap 'rm -rf -- "$STAGE"' EXIT
mkdir "$STAGE/cloud-run-fixture"
cp "$SOURCE/verify-fixture-purchase.mjs" "$SOURCE/live-fixture-purchase.mjs" "$STAGE/"
cp "$HERE/server.mjs" "$STAGE/cloud-run-fixture/"
cp "$HERE/Dockerfile" "$STAGE/Dockerfile"
gcloud run deploy "$SERVICE" --project="$PROJECT" --region="$REGION" \
  --source="$STAGE" --service-account="$RUNTIME" \
  --build-service-account="projects/$PROJECT/serviceAccounts/$BUILDER" \
  --no-allow-unauthenticated --invoker-iam-check --ingress=all \
  --min-instances=0 --max-instances=1 --cpu=1 --memory=512Mi \
  --concurrency=4 --timeout=70 --port=8080 --quiet
gcloud run services add-iam-policy-binding "$SERVICE" --project="$PROJECT" --region="$REGION" \
  --member="user:$OPERATOR" --role=roles/run.invoker --condition=None --quiet
gcloud run services get-iam-policy "$SERVICE" --project="$PROJECT" --region="$REGION" --format=json | private_policy
[[ "$(gcloud run services describe "$SERVICE" --project="$PROJECT" --region="$REGION" --format='value(spec.template.spec.serviceAccountName)')" == "$RUNTIME" ]] ||
  { echo 'STOP: deployed runtime identity mismatch.'; exit 2; }
URL="$(gcloud run services describe "$SERVICE" --project="$PROJECT" --region="$REGION" --format='value(status.url)')"
[[ "$URL" =~ ^https://[a-z0-9-]+\.run\.app$ ]] || { echo 'STOP: unexpected service URL'; exit 2; }
# Anonymous must be blocked by Cloud Run (not by application code). Do not follow redirects.
CODE="$(curl --silent --show-error --max-time 30 --output /dev/null --write-out '%{http_code}' "$URL/health")"
if [[ "$CODE" != 401 && "$CODE" != 403 ]]; then
  echo "STOP: unexpected anonymous HTTP $CODE; restricting service ingress."
  gcloud run services update "$SERVICE" --project="$PROJECT" --region="$REGION" \
    --ingress=internal --invoker-iam-check --quiet
  exit 2
fi
echo "ANONYMOUS INVOCATION BLOCKED HTTP $CODE"
# Use stdin for credentials, not a process argument, shell history or logs.
gcloud auth print-identity-token | python3 "$HERE/smoke-private-fixture.py" "$URL"
echo 'PRIVATE CLOUD RUN FIXTURE DEPLOYED / NO PURCHASE OR PLAY WRITE'
