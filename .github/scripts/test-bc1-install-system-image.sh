#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/bc1-install-system-image.sh"
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
# Stub only the download and delay. The real yes pipeline must not turn a
# successful installer exit into failure under pipefail.
timeout() {
  local expected=(--kill-after=10s 300s sdkmanager --install 'system-images;android-35;google_apis;x86_64' --channel=0)
  [[ "$#" == "${#expected[@]}" ]] || return 99
  local arg i=0 call
  for arg in "$@"; do
    [[ "$arg" == "${expected[i]}" ]] || return 99
    i=$((i+1))
  done
  call=$(cat "$work/calls")
  printf '%s\n' "$((call+1))" > "$work/calls"
  return "${results[call]:-98}"
}
sleep() { [[ "$*" == 5 ]] || return 99; sleeps=$((sleeps+1)); }
passed=0 failed=0
check() {
  local name=$1 want_status=$2 want_calls=$3 want_sleeps=$4 status=0
  shift 4
  results=("$@")
  printf '0\n' > "$work/calls"
  sleeps=0
  bc1_install_system_image || status=$?
  if [[ "$status $(cat "$work/calls") $sleeps" == "$want_status $want_calls $want_sleeps" ]]; then
    printf 'PASS: %s\n' "$name"; passed=$((passed+1))
  else
    printf 'FAIL: %s (status=%s calls=%s sleeps=%s)\n' "$name" "$status" "$(cat "$work/calls")" "$sleeps"; failed=$((failed+1))
  fi
}
check first-success 0 1 0 0
check zip-failure-then-success 0 2 1 1 0
check timeout-then-success 0 2 1 124 0
check persistent-zip-failure 1 2 1 1 1
check final-timeout 124 2 1 1 124
printf 'System image installer: %s passed, %s failed, 0 skipped\n' "$passed" "$failed"
[[ "$failed" == 0 ]]
