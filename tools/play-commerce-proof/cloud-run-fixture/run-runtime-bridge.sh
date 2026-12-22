#!/usr/bin/env bash
# One read-only Google Play query + isolated D1 observation. No acknowledgement.
set -euo pipefail
PROJECT=syriacplatform-commerce-test
HERE="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
NUMBER="$(gcloud projects describe "$PROJECT" --format='value(projectNumber)')"
[[ "$NUMBER" == 686953482788 ]] || { echo 'STOP: wrong project.'; exit 2; }
URL="https://syriac-commerce-read-fixture-$NUMBER.europe-west1.run.app"
gcloud auth print-identity-token | python3 "$HERE/verify-and-record.py" "$URL" "$NUMBER"
