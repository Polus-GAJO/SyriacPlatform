#!/usr/bin/env bash
# Corrected test generation only, existing service/key/secret version untouched until deploy.
set -euo pipefail
umask 077
PROJECT=syriacplatform-commerce-test
REGION=europe-west1
NUMBER=686953482788
SERVICE=syriac-commerce-network-library
RUNTIME="syriac-commerce-runtime@$PROJECT.iam.gserviceaccount.com"
BUILDER="syriac-commerce-builder@$PROJECT.iam.gserviceaccount.com"
SECRET=syriac-network-library-fixture-v1
ROOT="https://$SERVICE-$NUMBER.$REGION.run.app"
WORKER=https://syriac-commerce-network-ledger-v2.poles-gajuo.workers.dev/batch
DIR="$HOME/.syriac-network-library-v1"
PUBLIC="$DIR/corrected-public-v2/public"
ORIGINAL=7db63f0e-98dc-4bdb-8182-13f99dc377ac
OLD_REV=syriac-commerce-network-library-00002-x22
VERSION=2
HERE="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
REPO="$(cd -- "$HERE/../../.." && pwd)"
die(){ echo "STOP: $1" >&2; exit 2; }
[[ $# == 1 && "$1" =~ ^[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}$ && "$1" != "$ORIGINAL" &&
   "$1" != c6a0aa82-8246-44ea-9c38-30f9dee53a3c && "$1" != 2083ca21-04db-4217-829c-f32769724817 ]] || die 'Pass the NEW corrected D1 UUID only.'
DB="$1"
[[ "$(gcloud projects describe "$PROJECT" --format='value(projectNumber)')" == "$NUMBER" ]] || die 'wrong project'
BILLING="$(gcloud billing projects describe "$PROJECT" --format='value(billingEnabled)')"
[[ "${BILLING,,}" == true ]] || die 'billing disabled'
[[ "$(gcloud iam service-accounts describe "$RUNTIME" --project="$PROJECT" --format='value(uniqueId)')" == 105590479189381455548 ]] || die 'wrong runtime'
node "$HERE/verify-transition.mjs" "$DIR/public" "$PUBLIC" >/dev/null
[[ "$(curl -sS --max-time 20 -o /dev/null -w '%{http_code}' -X POST -H 'Content-Type: application/json' -d '{}' "$WORKER")" == 401 ]] || die 'corrected Worker not ready'
# Refuse changed routing or deployment rather than overwrite unknown service state.
gcloud run services describe "$SERVICE" --project="$PROJECT" --region="$REGION" --format=json |
  node -e '
    const s=JSON.parse(require("node:fs").readFileSync(0,"utf8")),rev=process.argv[1],t=s.status?.traffic;
    if(s.metadata?.name!=="syriac-commerce-network-library"||s.status?.latestReadyRevisionName!==rev||
      t?.length!==1||t[0].revisionName!==rev||t[0].percent!==100)process.exit(1);' "$OLD_REV" || die 'Original active revision changed.'
INSTALLATION="$(gcloud run revisions describe "$OLD_REV" --project="$PROJECT" --region="$REGION" --format=json |
  node -e '
    const r=JSON.parse(require("node:fs").readFileSync(0,"utf8")),db=process.argv[1],sa=process.argv[2],rev=process.argv[3];
    const c=r.spec?.containers,e=c?.[0]?.env;
    const val=n=>{const a=e?.filter(x=>x.name===n);return a?.length===1?a[0].value:null;};
    const k=val("NETWORK_INSTALLATION_SPKI");
    if(r.metadata?.name!==rev||r.metadata?.labels?.["serving.knative.dev/service"]!=="syriac-commerce-network-library"||
      r.spec?.serviceAccountName!==sa||c?.length!==1||val("NETWORK_TARGET_DB")!==db||
      val("NETWORK_ACK_UNTIL")!=="0"||val("NETWORK_FIXTURE_GENERATION")!==null||!/^[a-f0-9]{182}$/.test(k??""))process.exit(1);
    process.stdout.write(k);' "$ORIGINAL" "$RUNTIME" "$OLD_REV")" || die 'Original installation identity refused.'
node --input-type=module -e "import {keyInfo} from '$REPO/services/occasion-commerce/installation-request.mjs'; keyInfo(process.argv[1])" "$INSTALLATION"
# Verify retained private key and source key without displaying or saving secret values.
gcloud secrets versions access "$VERSION" --secret="$SECRET" --project="$PROJECT" | node -e '
  const fs=require("node:fs"),crypto=require("node:crypto"),dir=process.argv[1],v=JSON.parse(fs.readFileSync(0,"utf8"));
  const pub=crypto.createPublicKey(v.decisionPem).export({format:"der",type:"spki"}).toString("hex");
  if(pub!==fs.readFileSync(dir+"/decision-spki.hex","utf8").trim()||v.sourceKey!==fs.readFileSync(dir+"/source-key.hex","utf8").trim()||
    !/^[a-f0-9]{32}$/.test(v.r2AccessKeyId)||!/^[a-f0-9]{64}$/.test(v.r2SecretAccessKey))process.exit(1);' "$DIR"
gcloud secrets versions access "$VERSION" --secret="$SECRET" --project="$PROJECT" |
  node "$HERE/diagnose-retained-r2.mjs" "$PUBLIC/app-assets/commerce-network"
echo 'ORIGINAL PHONE KEY / AUTHORITY / SECRET VERSION 2 RETAINED / CORRECTED R2 DIGEST VERIFIED'
echo 'Update ONLY existing test Cloud Run service, new D1/Worker, acknowledgement disabled. Cloud usage may incur charges.'
read -r -p 'Type DEPLOY CORRECTED READONLY to continue: ' answer
[[ "$answer" == 'DEPLOY CORRECTED READONLY' ]] || die 'cancelled'
STAGE="$(mktemp -d)"
trap 'rm -rf -- "$STAGE"' EXIT
FILES=(services/occasion-commerce/{commerce-sql,catalog-binding,entitlement-decision,google-play-read,http-boundary,installation-request,occasion-ledger,paid-download,reconcile-purchase,sandbox-authority,scope}.mjs
  tools/play-commerce-proof/network-library/{d1-wire,d1-client,server}.mjs
  tools/play-commerce-proof/cloud-run-fixture/server.mjs
  tools/play-commerce-proof/runtime-d1-fixture/{wire,send}.mjs
  tools/play-commerce-proof/{verify-fixture-purchase,live-fixture-purchase}.mjs)
for f in "${FILES[@]}"; do mkdir -p "$STAGE/$(dirname "$f")"; cp "$REPO/$f" "$STAGE/$f"; done
ASSET="$STAGE/tools/play-commerce-proof/network-library/public-assets"
mkdir "$ASSET"
for f in config.json catalog.json catalog-signature.hex; do cp "$PUBLIC/app-assets/commerce-network/$f" "$ASSET/$f"; done
cp "$HERE/Dockerfile" "$STAGE/Dockerfile"
gcloud run deploy "$SERVICE" --project="$PROJECT" --region="$REGION" \
  --source="$STAGE" --service-account="$RUNTIME" --build-service-account="projects/$PROJECT/serviceAccounts/$BUILDER" \
  --allow-unauthenticated --invoker-iam-check --ingress=all --min-instances=0 --max-instances=1 --cpu=1 --memory=512Mi \
  --concurrency=2 --timeout=240 --port=8080 \
  --set-env-vars="NETWORK_TARGET_DB=$DB,NETWORK_INSTALLATION_SPKI=$INSTALLATION,NETWORK_ACK_UNTIL=0,NETWORK_FIXTURE_GENERATION=2" \
  --set-secrets="/run/secrets/network-fixture/config.json=$SECRET:$VERSION" --quiet
health="$(curl -fsS --max-time 60 "$ROOT/health")"
[[ "$health" == '{"status":"NETWORK_FIXTURE_READY","testOnly":true,"generation":2,"catalogSha256":"6c2297ceeff5d97c5986eb6f96c196fa0bd23b5ce1a5f43d52398ac9f22834fc"}' ]] || die 'corrected health not confirmed.'
http="$(curl -sS --max-time 30 -o /dev/null -w '%{http_code}' -X POST -H 'Content-Type: application/json' -d '{}' "$ROOT/v1/purchase/challenge")"
[[ "$http" == 403 ]] || die 'unenrolled request not refused'
echo 'CORRECTED NETWORK HOST READY / CATALOG V2 / R2 DIGEST VERIFIED / ANONYMOUS HTTP 403'
echo 'ACKNOWLEDGEMENT DISABLED / NO PLAY WRITE / OLD D1 AND WORKER RETAINED'
