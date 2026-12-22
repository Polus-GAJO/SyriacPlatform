#!/usr/bin/env bash
# Cloud Shell only. Never enable shell tracing while entering identifiers.
set +x
set -euo pipefail
umask 077
cd -- "$(dirname -- "${BASH_SOURCE[0]}")"
mode="${1:-prepare}"
if [[ $# -gt 1 || ! "$mode" =~ ^(prepare|read-only|ack-test)$ ]]; then exit 2; fi
dir="$HOME/.syriacplatform-commerce-fixture"
mkdir -p -m 700 -- "$dir"
if [[ -L "$dir" || ! -d "$dir" || ! -O "$dir" || "$(stat -c %a "$dir")" != 700 ]]; then
  echo 'PRIVATE FIXTURE DIRECTORY REQUIRED'; exit 2
fi
if [[ -L "$dir/operator.lock" ]]; then exit 2; fi
exec 9>"$dir/operator.lock"
if ! flock -n 9; then echo 'ANOTHER FIXTURE OPERATION IS RUNNING'; exit 2; fi
if [[ "$mode" == prepare ]]; then
  node live-fixture-operator.mjs prepare; exit
fi
if [[ "$mode" == ack-test ]]; then
  printf '%s\n' 'TEST ONLY: one Console order, test card, no real payment, no Occasion licence.'
  read -r -p 'Type ACK TEST to authorize this test confirmation: ' approval
  [[ "$approval" == 'ACK TEST' ]] || exit 2
fi
read -rs -p 'Copy the matching GPA order ID from Play Console, paste once, then Enter: ' order
printf '\n'
read -rs -p 'Copy purchase token, paste once, then Enter: ' token
printf '\n'
# Shell variables are not exported; left side is bash builtin printf.
printf '%s\n%s\n' "$order" "$token" | node live-fixture-operator.mjs "$mode"
unset order token
