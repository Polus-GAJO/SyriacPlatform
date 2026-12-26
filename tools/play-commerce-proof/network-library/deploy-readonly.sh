#!/usr/bin/env bash
# Deploy only the dedicated read-only integration host, after verified public
# assets and Play-installed phone public SPKI are available. No permission
# escalation, no acknowledgements, no reset or production resources.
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
WORKER=https://syriac-commerce-network-ledger.poles-gajuo.workers.dev/batch
DIR="$HOME/.syriac-network-library-v1"
HERE="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
REPO="$(cd -- "$HERE/../../.." && pwd)"
die(){ echo "STOP: $1" >&2; exit 2; }
[[ $# -ge 1 && $# -le 2 && "$1" =~ ^[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}$ ]] || die 'Pass the verified dedicated D1 database ID and optional repaired secret version.'
DB="$1"
VERSION="${2:-1}"
[[ "$VERSION" =~ ^[1-9][0-9]*$ ]] || die 'invalid explicit secret version'
if [[ $# == 2 ]]; then
  [[ "$VERSION" != 1 && "$DB" == 7db63f0e-98dc-4bdb-8182-13f99dc377ac ]] || die 'wrong repair target'
fi
[[ "$(gcloud projects describe "$PROJECT" --format='value(projectNumber)')" == "$NUMBER" ]] || die 'wrong project'
BILLING="$(gcloud billing projects describe "$PROJECT" --format='value(billingEnabled)')"
[[ "${BILLING,,}" == true ]] || die 'billing disabled'
[[ "$(gcloud iam service-accounts describe "$RUNTIME" --project="$PROJECT" --format='value(uniqueId)')" == 105590479189381455548 ]] || die 'wrong runtime'
[[ -f "$DIR/decision.pem" && -f "$DIR/source-key.hex" && -d "$DIR/public/app-assets/commerce-network" ]] || die 'missing original prepared assets or private state'
node "$HERE/verify-public.mjs" "$DIR/public" >/dev/null
[[ "$(curl -sS --max-time 20 -o /dev/null -w '%{http_code}' -X POST -H 'Content-Type: application/json' -d '{}' "$WORKER")" == 401 ]] || die 'Worker not ready'
# Enrolment is the PUBLIC key from the actual Play-installed fixture, never
# its private key, purchase token or a pairing code. Read exactly once.
if [[ $# == 2 ]]; then
  # Reuse the exact PUBLIC key originally submitted for the failed read-only
  # revision, not a new phone key. No secret payload is returned by describe.
  INSTALLATION="$(gcloud run revisions describe "$SERVICE-00001-tmg" --project="$PROJECT" --region="$REGION" --format=json |
    node -e '
      const r=JSON.parse(require("node:fs").readFileSync(0,"utf8")),db=process.argv[1],sa=process.argv[2];
      const c=r.spec?.containers, e=c?.[0]?.env;
      const val=n=>{const a=e?.filter(x=>x.name===n);return a?.length===1?a[0].value:null;};
      const k=val("NETWORK_INSTALLATION_SPKI");
      if(r.metadata?.name!=="syriac-commerce-network-library-00001-tmg"||
        r.metadata?.labels?.["serving.knative.dev/service"]!=="syriac-commerce-network-library"||
        r.spec?.serviceAccountName!==sa||c?.length!==1||
        val("NETWORK_TARGET_DB")!==db||val("NETWORK_ACK_UNTIL")!=="0"||
        !/^[a-f0-9]{182}$/.test(k??""))process.exit(1);
      process.stdout.write(k);' "$DB" "$RUNTIME")" || die 'original installation/target could not be verified'
  echo 'ORIGINAL PLAY INSTALLATION PUBLIC KEY RETAINED'
else
  read -r -p 'Paste installation PUBLIC SPKI (182 lowercase hex characters): ' INSTALLATION
fi
[[ "$INSTALLATION" =~ ^[a-f0-9]{182}$ ]] || die 'invalid public SPKI'
node --input-type=module -e "import {keyInfo} from '$REPO/services/occasion-commerce/installation-request.mjs'; keyInfo(process.argv[1])" "$INSTALLATION" || die 'invalid public key'
echo 'TEST-ONLY READ-ONLY CLOUD RUN + SECRET MANAGER / NO PLAY WRITE / READ-ONLY SCOPED R2 KEY REQUIRED'
echo 'Cloud Build, Artifact Registry, Cloud Run and Secret Manager may incur charges; max one instance is not a spending cap.'
read -r -p 'Type DEPLOY READONLY NETWORK to continue: ' answer
[[ "$answer" == 'DEPLOY READONLY NETWORK' ]] || die 'cancelled'
gcloud services enable secretmanager.googleapis.com --project="$PROJECT"
# Secret creation is one-time only. Do not rotate private keys or replace an
# existing version in an attempt to clear an already committed D1 trust pin.
if ! gcloud secrets describe "$SECRET" --project="$PROJECT" >/dev/null 2>&1; then
  [[ "$VERSION" == 1 ]] || die 'repair requires original existing secret' 
  read -r -s -p 'Sandbox R2 Object Read only Access Key ID (32 hex): ' R2_ACCESS; echo
  read -r -s -p 'Sandbox R2 Object Read only Secret Access Key (64 hex): ' R2_SECRET; echo
  [[ "$R2_ACCESS" =~ ^[a-f0-9]{32}$ && "$R2_SECRET" =~ ^[a-f0-9]{64}$ ]] || die 'invalid R2 key shape'
  # Feed R2 values via stdin, never command arguments, env vars, logs, or git.
  printf '%s\n%s\n' "$R2_ACCESS" "$R2_SECRET" | node -e '
    const fs=require("node:fs"),dir=process.argv[1],v=fs.readFileSync(0,"utf8").trim().split("\n");
    process.stdout.write(JSON.stringify({decisionPem:fs.readFileSync(dir+"/decision.pem","utf8"),sourceKey:fs.readFileSync(dir+"/source-key.hex","utf8").trim(),r2AccessKeyId:v[0],r2SecretAccessKey:v[1]}));' "$DIR" |
    gcloud secrets create "$SECRET" --project="$PROJECT" --replication-policy=automatic --data-file=-
  unset R2_ACCESS R2_SECRET
fi
# Read existing secret only through a pipe; verify original authority and
# source key shape/content, no secrets printed or staged.
gcloud secrets versions access "$VERSION" --secret="$SECRET" --project="$PROJECT" | node -e '
  const fs=require("node:fs"),crypto=require("node:crypto"),dir=process.argv[1],v=JSON.parse(fs.readFileSync(0,"utf8"));
  const pub=crypto.createPublicKey(v.decisionPem).export({format:"der",type:"spki"}).toString("hex");
  if(pub!==fs.readFileSync(dir+"/decision-spki.hex","utf8").trim()||v.sourceKey!==fs.readFileSync(dir+"/source-key.hex","utf8").trim()||
    !/^[a-f0-9]{32}$/.test(v.r2AccessKeyId)||!/^[a-f0-9]{64}$/.test(v.r2SecretAccessKey))process.exit(1);' "$DIR"
# Validate the explicitly selected version against the exact object BEFORE build.
gcloud secrets versions access "$VERSION" --secret="$SECRET" --project="$PROJECT" |
  node "$HERE/diagnose-retained-r2.mjs" "$DIR/public/app-assets/commerce-network"
echo "USING VERIFIED SECRET VERSION $VERSION"
gcloud secrets add-iam-policy-binding "$SECRET" --project="$PROJECT" --member="serviceAccount:$RUNTIME" --role=roles/secretmanager.secretAccessor --condition=None >/dev/null
STAGE="$(mktemp -d)"
trap 'rm -rf -- "$STAGE"' EXIT
# Strict source whitelist; no private state, keys, paid ZIP, free ZIP, or
# author content sent into a build context.
FILES=(services/occasion-commerce/{commerce-sql,catalog-binding,entitlement-decision,google-play-read,http-boundary,installation-request,occasion-ledger,paid-download,reconcile-purchase,sandbox-authority,scope}.mjs
  tools/play-commerce-proof/network-library/{d1-wire,d1-client,server}.mjs
  tools/play-commerce-proof/cloud-run-fixture/server.mjs
  tools/play-commerce-proof/runtime-d1-fixture/{wire,send}.mjs
  tools/play-commerce-proof/{verify-fixture-purchase,live-fixture-purchase}.mjs)
for f in "${FILES[@]}"; do mkdir -p "$STAGE/$(dirname "$f")"; cp "$REPO/$f" "$STAGE/$f"; done
ASSET="$STAGE/tools/play-commerce-proof/network-library/public-assets"
mkdir "$ASSET"
for f in config.json catalog.json catalog-signature.hex; do cp "$DIR/public/app-assets/commerce-network/$f" "$ASSET/$f"; done
cp "$HERE/Dockerfile" "$STAGE/Dockerfile"
gcloud run deploy "$SERVICE" --project="$PROJECT" --region="$REGION" \
  --source="$STAGE" --service-account="$RUNTIME" --build-service-account="projects/$PROJECT/serviceAccounts/$BUILDER" \
  --allow-unauthenticated --invoker-iam-check --ingress=all --min-instances=0 --max-instances=1 --cpu=1 --memory=512Mi \
  --concurrency=2 --timeout=240 --port=8080 \
  --set-env-vars="NETWORK_TARGET_DB=$DB,NETWORK_INSTALLATION_SPKI=$INSTALLATION,NETWORK_ACK_UNTIL=0" \
  --set-secrets="/run/secrets/network-fixture/config.json=$SECRET:$VERSION" --quiet
health="$(curl -fsS --max-time 60 "$ROOT/health")"
[[ "$health" == '{"status":"NETWORK_FIXTURE_READY","testOnly":true}' ]] || die 'unexpected health response'
http="$(curl -sS --max-time 30 -o /dev/null -w '%{http_code}' -X POST -H 'Content-Type: application/json' -d '{}' "$ROOT/v1/purchase/challenge")"
[[ "$http" == 403 ]] || die 'unenrolled request not refused'
echo 'NETWORK TEST HOST READY / R2 DIGEST VERIFIED / ANONYMOUS PURCHASE CHALLENGE HTTP 403'
echo 'ACKNOWLEDGEMENT DISABLED / NO PLAY WRITE OR REAL ENTITLEMENT'
