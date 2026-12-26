#!/usr/bin/env bash
# Local Cloud Shell preparation only. No IAM/Cloud Run/Play/D1/R2 changes.
set -euo pipefail
umask 077
HERE="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
DIR="$HOME/.syriac-network-library-v1"
HOST=syriac-commerce-network-library-686953482788.europe-west1.run.app
die(){ echo "STOP: $1" >&2; exit 2; }
[[ $# == 1 && "$1" =~ ^[a-f0-9]{32}$ ]] || die 'Pass the public Cloudflare account ID (32 lowercase hex characters).'
ACCOUNT="$1"
if [[ -e "$DIR" ]]; then
  [[ -d "$DIR" && -f "$DIR/public-fixture.zip" && -f "$DIR/r2-account-id" &&
     "$(cat "$DIR/r2-account-id")" == "$ACCOUNT" ]] || die 'Existing state cannot be regenerated or replaced.'
  echo "EXISTING PUBLIC ARCHIVE RETAINED: $DIR/public-fixture.zip"
  exit 0
fi
command -v openssl >/dev/null && command -v node >/dev/null && command -v zip >/dev/null || die 'Required tools missing.'
STAGE="$(mktemp -d "$HOME/.network-library-init.XXXXXXXX")"
trap 'rm -rf -- "$STAGE"' EXIT
openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-256 -out "$STAGE/decision.pem"
openssl pkey -in "$STAGE/decision.pem" -pubout -outform DER | od -An -v -tx1 | tr -d ' \n' > "$STAGE/decision-spki.hex"
openssl rand -hex 32 > "$STAGE/source-key.hex"
printf '%s\n' "$ACCOUNT" > "$STAGE/r2-account-id"
node "$HERE/../prepare-network-library-fixture.mjs" "$STAGE/public" "$HOST" "$ACCOUNT" network-library-authority-v1 "$STAGE/decision-spki.hex"
# Exact files only, never package the containing directory/private state.
(cd "$STAGE/public" && zip -q -r "$STAGE/public-fixture.zip" app-assets occasion-990012-*.zip)
[[ ! -e "$DIR" ]] || die 'State already exists.'
mv -T -- "$STAGE" "$DIR"
trap - EXIT
echo "PUBLIC ARCHIVE READY: $DIR/public-fixture.zip"
echo 'PRIVATE DECISION AND SOURCE KEYS RETAINED IN CLOUD SHELL / NO DEPLOYMENT'
echo 'Download only the public archive:'
echo "cloudshell download $DIR/public-fixture.zip"
