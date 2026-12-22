#!/usr/bin/env bash
set +x
set -euo pipefail
umask 077
cd -- "$(dirname -- "${BASH_SOURCE[0]}")"
mode="${1:-prepare}"
if [[ $# -gt 1 || ! "$mode" =~ ^(prepare|export)$ ]]; then exit 2; fi
dir="$HOME/.syriacplatform-commerce-fixture"
if [[ -L "$dir" || ! -d "$dir" || ! -O "$dir" || "$(stat -c %a "$dir")" != 700 || -L "$dir/operator.lock" ]]; then
  echo 'EXISTING PRIVATE FIXTURE DIRECTORY REQUIRED'; exit 2
fi
exec 9>"$dir/operator.lock"
if ! flock -n 9; then echo 'ANOTHER FIXTURE OPERATION IS RUNNING'; exit 2; fi
if [[ "$mode" == prepare ]]; then node d1-live-fixture-export.mjs prepare; exit; fi
read -r -p 'Paste D1 challenge, then Enter: ' challenge
read -rs -p 'Copy the SAME Console order ID, paste once, then Enter: ' order
printf '\n'
read -rs -p 'Copy the SAME purchase token, paste once, then Enter: ' token
printf '\n'
printf '%s\n%s\n%s\n' "$challenge" "$order" "$token" | node d1-live-fixture-export.mjs export
unset challenge order token
