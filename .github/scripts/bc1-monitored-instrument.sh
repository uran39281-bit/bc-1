#!/usr/bin/env bash
# Run exactly one instrumentation invocation with bounded external-ANR monitoring.
set -euo pipefail
out=${1:?monitor evidence directory required}
shift
mkdir -p "$out"
monitor_pid=
stop="$out/stop"
rm -f "$stop"
finish_monitor() {
  touch "$stop"
  if [ -n "$monitor_pid" ]; then
    local status=0
    wait "$monitor_pid" || status=$?
    monitor_pid=
    return "$status"
  fi
}
trap 'finish_monitor || true' EXIT
monitor_windows() {
  local n=0
  while [ ! -e "$stop" ]; do
    timeout 30s bash .github/scripts/bc1-recover-launcher.sh "$out/window-$n.txt" || return 1
    n=$((n+1))
    sleep 2
  done
}
failed=0
if [[ ${GITHUB_ACTIONS:-} == true ]]; then
  serial=$(adb get-serialno) || exit 1
  if [[ $serial =~ ^emulator-[0-9]+$ ]]; then
    monitor_windows >"$out/monitor.log" 2>&1 &
    monitor_pid=$!
  fi
fi
adb shell am instrument "$@" || failed=1
finish_monitor || failed=1
trap - EXIT
exit "$failed"
