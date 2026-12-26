#!/usr/bin/env bash
# Only replace the R2 credentials in the dedicated test secret, with an
# explicitly verified new secret version. No Cloud Run deploy in this script.
set -euo pipefail
umask 077
PROJECT=syriacplatform-commerce-test
DIR="$HOME/.syriac-network-library-v1"
HERE="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
die(){ echo "STOP: $1" >&2; exit 2; }
[[ "$(gcloud projects describe "$PROJECT" --format='value(projectNumber)')" == 686953482788 ]] || die 'wrong project'
node "$HERE/verify-public.mjs" "$DIR/public" >/dev/null
gcloud secrets describe syriac-network-library-fixture-v1 --project="$PROJECT" >/dev/null
echo 'Use a NEW R2 Account API token: Object Read only, syriacplatform-sandbox bucket ONLY.'
echo 'New credentials are tested against the exact synthetic archive BEFORE adding a secret version.'
echo 'The old secret version, installation key, authority key and D1 are retained.'
read -r -s -p 'NEW R2 Access Key ID (32 hex): ' R2_ACCESS; echo
read -r -s -p 'NEW R2 Secret Access Key (64 hex): ' R2_SECRET; echo
[[ "$R2_ACCESS" =~ ^[a-f0-9]{32}$ && "$R2_SECRET" =~ ^[a-f0-9]{64}$ ]] || die 'invalid R2 credentials shape'
read -r -p 'Type VERIFY AND SAVE R2 to continue: ' answer
[[ "$answer" == 'VERIFY AND SAVE R2' ]] || die 'cancelled'
VERSION="$(printf '%s\n%s\n' "$R2_ACCESS" "$R2_SECRET" | node "$HERE/prepare-r2-repair.mjs" "$DIR")"
unset R2_ACCESS R2_SECRET
[[ "$VERSION" =~ ^[1-9][0-9]*$ && "$VERSION" != 1 ]] || die 'unexpected new secret version'
echo "R2 REPAIR VERIFIED / SECRET VERSION $VERSION"
echo 'No Cloud Run deployment, D1 reset or Play write performed.'
echo "Next: bash tools/play-commerce-proof/network-library/deploy-readonly.sh 7db63f0e-98dc-4bdb-8182-13f99dc377ac $VERSION"
