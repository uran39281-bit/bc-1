#!/usr/bin/env bash
# Recover only confirmed, allowlisted external ANRs on a disposable Actions emulator.
# Never hide app ANRs or disable Android's error dialogs.
set -euo pipefail
watch=false
if [[ ${1:-} == --watch ]]; then watch=true; shift; fi
log=${1:?window log path required}
stop=${2:-}
snapshot() {
  local state
  state=$(timeout -k 5s 15s adb shell dumpsys window) || return 1
  printf '%s\n' "$state" | grep -E 'mCurrentFocus=|mFocusedApp='
}
: > "$log"
external_anr() {
  if grep -Eq 'mCurrentFocus=.*Application Not Responding: com\.google\.android\.apps\.nexuslauncher\}' <<< "$1"; then
    printf '%s\n' com.google.android.apps.nexuslauncher
  elif grep -Eq 'mCurrentFocus=.*Application Not Responding: com\.google\.android\.apps\.messaging\}' <<< "$1"; then
    printf '%s\n' com.google.android.apps.messaging
  else
    return 1
  fi
}
assert_ci_emulator() {
  local serial
  serial=$(timeout -k 5s 15s adb get-serialno) || return 1
  if [[ ${GITHUB_ACTIONS:-} != true || ! $serial =~ ^emulator-[0-9]+$ ]]; then
    echo 'Refusing external ANR recovery outside a disposable CI emulator' >&2
    return 1
  fi
}
recover() {
  local state=$1 package attempt
  if ! package=$(external_anr "$state"); then
    # Preserve all other crash/ANR dialogs for failure reporting; do not touch them.
    if grep -Eq 'mCurrentFocus=.*(Application Not Responding:|Application Error:)' <<< "$state"; then return 1; fi
    return 0
  fi
  assert_ci_emulator || return 1
  for attempt in 1 2 3; do
    echo "External ANR recovery $attempt for $package" | tee -a "$log"
    timeout -k 5s 15s adb shell am force-stop --user 0 "$package" || return 1
    sleep 2
    state=$(snapshot) || return 1
    printf '%s\n' "$state" >> "$log"
    if [[ $(external_anr "$state" || true) != "$package" ]]; then
      # A different ANR or crash dialog is not successful recovery.
      if grep -Eq 'mCurrentFocus=.*(Application Not Responding:|Application Error:)' <<< "$state"; then return 1; fi
      return 0
    fi
  done
  echo 'External ANR still visible after three attempts' >&2
  return 1
}
if $watch; then
  [[ -n $stop ]] || exit 1
  assert_ci_emulator || exit 1
  # A resize can stall the launcher *after* installation, while the activity is
  # actually being tested. Stop that confirmed foreign process, not its dialog's
  # Wait button (which repeatedly brought the ANR back in run 582).
  while [[ ! -e $stop ]]; do
    state=$(snapshot) || exit 1
    printf '%s\n' "$state" >> "$log"
    recover "$state" || exit 1
    sleep 1
  done
else
  state=$(snapshot) || exit 1
  printf '%s\n' "$state" >> "$log"
  recover "$state"
fi
