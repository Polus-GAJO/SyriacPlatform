#!/usr/bin/env bash
# Read-only diagnosis of the original failed deployment. Never print secrets,
# signed URLs or provider bodies; never redeploy, rotate or reset.
set -euo pipefail
PROJECT=syriacplatform-commerce-test
SECRET=syriac-network-library-fixture-v1
DIR="$HOME/.syriac-network-library-v1"
HERE="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
echo 'CHECKING ORIGINAL FAILED CLOUD RUN REVISION'
gcloud logging read 'resource.type="cloud_run_revision" AND resource.labels.service_name="syriac-commerce-network-library" AND resource.labels.revision_name="syriac-commerce-network-library-00001-tmg" AND logName="projects/syriacplatform-commerce-test/logs/run.googleapis.com%2Fstderr"' \
  --project="$PROJECT" --freshness=7d --limit=20 --format='value(textPayload)'
echo 'CHECKING RETAINED R2 CREDENTIALS / EXACT SYNTHETIC ARCHIVE / READ ONLY'
node "$HERE/verify-public.mjs" "$DIR/public" >/dev/null
gcloud secrets versions access 1 --secret="$SECRET" --project="$PROJECT" |
  node "$HERE/diagnose-retained-r2.mjs" "$DIR/public/app-assets/commerce-network"
