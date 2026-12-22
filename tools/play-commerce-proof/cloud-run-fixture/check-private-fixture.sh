#!/usr/bin/env bash
# Resume only: inspect the already-deployed fixture; no IAM changes, builds,
# redeployment, purchase tokens, Google Play requests or D1 writes.
set -euo pipefail
PROJECT=syriacplatform-commerce-test
REGION=europe-west1
SERVICE=syriac-commerce-read-fixture
RUNTIME="syriac-commerce-runtime@$PROJECT.iam.gserviceaccount.com"
HERE="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_NUMBER="$(gcloud projects describe "$PROJECT" --format='value(projectNumber)')"
[[ "$PROJECT_NUMBER" =~ ^[0-9]+$ ]] || { echo 'STOP: unexpected project number.'; exit 2; }
EXPECTED_URL="https://$SERVICE-$PROJECT_NUMBER.$REGION.run.app"
private_policy() {
  python3 -c 'import sys,json
p=json.load(sys.stdin)
if any(m in ("allUsers","allAuthenticatedUsers") for b in p.get("bindings",[]) for m in b.get("members",[])):
    sys.exit("STOP: public IAM binding found")'
}
gcloud projects get-iam-policy "$PROJECT" --format=json | private_policy
gcloud run services get-iam-policy "$SERVICE" --project="$PROJECT" --region="$REGION" --format=json | private_policy
URL="$(gcloud run services describe "$SERVICE" --project="$PROJECT" --region="$REGION" --format=json |
  python3 -c 'import sys,json
d=json.load(sys.stdin)
if d.get("spec",{}).get("template",{}).get("spec",{}).get("serviceAccountName") != sys.argv[1]:
    sys.exit("STOP: deployed runtime identity mismatch")
if str(d.get("metadata",{}).get("annotations",{}).get("run.googleapis.com/invoker-iam-disabled","false")).lower() != "false":
    sys.exit("STOP: Cloud Run invoker IAM check disabled or unknown")
if d.get("status",{}).get("url") != sys.argv[2]:
    sys.exit("STOP: unexpected regional service URL")
print(sys.argv[2])' "$RUNTIME" "$EXPECTED_URL")"
echo 'EXISTING PRIVATE FIXTURE IDENTITY AND REGIONAL URL VERIFIED'
CODE="$(curl --silent --show-error --max-time 30 --output /dev/null --write-out '%{http_code}' "$URL/health")"
if [[ "$CODE" != 401 && "$CODE" != 403 ]]; then
  echo "STOP: unexpected anonymous HTTP $CODE; investigate/restrict ingress before proceeding."
  exit 2
fi
echo "ANONYMOUS INVOCATION BLOCKED HTTP $CODE"
gcloud auth print-identity-token | python3 "$HERE/smoke-private-fixture.py" "$URL" "$PROJECT_NUMBER"
echo 'PRIVATE CLOUD RUN FIXTURE DEPLOYED / NO PURCHASE OR PLAY WRITE'
