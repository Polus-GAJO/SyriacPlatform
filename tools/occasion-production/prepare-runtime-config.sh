#!/usr/bin/env bash
# Only the dedicated production runtime secret, no update to the held host.
set -euo pipefail
set +x
umask 077
cd "$(dirname "${BASH_SOURCE[0]}")/../.."
state="$HOME/.syriac-occasion-production-v1"
receipt="$state/runtime-config-v1.sha256"
die(){ echo "STOP: $*" >&2; exit 2; }
[[ -f "$state/project-number" && "$(cat "$state/project-number")" == 879756913301 && -f "$state/held-service-url" ]] || die 'Held production receipt missing.'
[[ "$(gcloud projects describe syriacplatform-commerce-prod --format='value(projectNumber)')" == 879756913301 ]] || die 'Production project refused.'
mkdir "$state/runtime-config-lock" || die 'Previous runtime credential operation not closed.'
trap 'unset R2_ACCESS R2_SECRET; rmdir "$state/runtime-config-lock"' EXIT
if [[ -f "$receipt" ]]; then
  node tools/occasion-production/runtime-config.mjs verify "$receipt"
  exit
fi
echo 'Use a NEW R2 Account API token: Object Read only, syriacplatform-occasions-production bucket ONLY.'
echo 'Creates one independent regional Secret Manager secret. Cloud costs may apply. No upload or Play permissions.'
echo 'Cloudflare permissions must be checked in the dashboard; the empty-list request verifies read access only.'
read -r -s -p 'NEW R2 Access Key ID (32 hex): ' R2_ACCESS; echo
read -r -s -p 'NEW R2 Secret Access Key (64 hex): ' R2_SECRET; echo
[[ "$R2_ACCESS" =~ ^[a-f0-9]{32}$ && "$R2_SECRET" =~ ^[a-f0-9]{64}$ ]] || die 'Credential shape refused.'
read -r -p 'Type SAVE PRODUCTION READ ONLY R2 to continue: ' answer
[[ "$answer" == 'SAVE PRODUCTION READ ONLY R2' ]] || die 'Cancelled.'
printf '%s\n%s\n' "$R2_ACCESS" "$R2_SECRET" | node tools/occasion-production/runtime-config.mjs create "$receipt"
unset R2_ACCESS R2_SECRET
