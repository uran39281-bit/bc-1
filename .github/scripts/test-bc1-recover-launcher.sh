#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
export PATH="$work:$PATH" GITHUB_ACTIONS=true
export CALLS="$work/calls" MOCK_STATE="$work/state" MOCK_COUNT="$work/count"
cat > "$work/adb" <<'MOCK'
#!/usr/bin/env bash
set -eu
printf '%s\n' "$*" >> "$CALLS"
case "$*" in
  'get-serialno') echo "${MOCK_SERIAL:-emulator-5554}";;
  'shell dumpsys window')
    if [[ $MOCK_MODE == broken ]]; then exit 2; fi
    cat "$MOCK_STATE";;
  'shell am force-stop --user 0 com.google.android.apps.nexuslauncher'|'shell am force-stop --user 0 com.google.android.apps.messaging')
    [[ $* == "shell am force-stop --user 0 ${MOCK_TARGET:-com.google.android.apps.nexuslauncher}" ]] || exit 4
    n=$(cat "$MOCK_COUNT"); echo $((n+1)) > "$MOCK_COUNT"
    if [[ $MOCK_MODE == recover ]]; then echo '  mCurrentFocus=Window{abc u0 com.google.android.apps.nexuslauncher/.NexusLauncherActivity}' > "$MOCK_STATE"; fi
    if [[ $MOCK_MODE == different ]]; then echo '  mCurrentFocus=Window{abc u0 Application Not Responding: com.google.android.apps.nexuslauncher}' > "$MOCK_STATE"; fi
    if [[ $MOCK_MODE == other ]]; then echo '  mCurrentFocus=Window{abc u0 Application Not Responding: com.blackice.bc1.preview59}' > "$MOCK_STATE"; fi;;
  *) exit 3;;
esac
MOCK
printf '#!/bin/bash\nexit 0\n' > "$work/sleep"
chmod +x "$work/adb" "$work/sleep"
launcher='  mCurrentFocus=Window{2dd05da u0 Application Not Responding: com.google.android.apps.nexuslauncher}'
failed=0
run() {
  export MOCK_MODE=$1 MOCK_SERIAL=$2 GITHUB_ACTIONS=$3
  printf '%s\n' "$4" > "$MOCK_STATE"; : > "$CALLS"; echo 0 > "$MOCK_COUNT"
  local status=0
  bash "$here/bc1-recover-launcher.sh" "$work/log" || status=$?
  if [[ $status == "$5" && $(cat "$MOCK_COUNT") == "$6" ]]; then
    printf 'PASS %s\n' "$7"
  else
    printf 'FAIL %s (exit=%s, stops=%s)\n' "$7" "$status" "$(cat "$MOCK_COUNT")"
    failed=$((failed+1))
  fi
}
run recover emulator-5554 true "$launcher" 0 1 'recorded run-373 launcher ANR clears'
grep -Fq "$launcher" "$work/log"
grep -Fq 'NexusLauncherActivity}' "$work/log"
run persistent emulator-5554 true "$launcher" 1 3 'persistent external ANR fails after bounded attempts'
run recover emulator-5554 true 'mCurrentFocus=Window{abc u0 com.blackice.bc1.preview59/.EditorActivity}' 0 0 'healthy focus untouched'
run recover emulator-5554 true 'mCurrentFocus=Window{abc u0 Application Not Responding: com.blackice.bc1.preview59}' 1 0 'app ANR untouched and fails preparation'
run recover physical-phone true "$launcher" 1 0 'physical phone refused'
run recover emulator-5554 false "$launcher" 1 0 'non-CI emulator refused'
run other emulator-5554 true "$launcher" 1 1 'new app ANR not treated as recovered'
run broken emulator-5554 true "$launcher" 1 0 'failed dumpsys is not a success'
# Exact external focus dialog from run 50556547701, shard 3, batches 1–5.
export MOCK_TARGET=com.google.android.apps.messaging
messaging='  mCurrentFocus=Window{dfcb2ff u0 Application Not Responding: com.google.android.apps.messaging}'
run recover emulator-5554 true "$messaging" 0 1 'recorded messaging ANR clears'
run persistent emulator-5554 true "$messaging" 1 3 'persistent messaging ANR fails after bounded attempts'
run recover physical-phone true "$messaging" 1 0 'messaging recovery refused on physical phone'
run recover emulator-5554 false "$messaging" 1 0 'messaging recovery refused outside CI'
run other emulator-5554 true "$messaging" 1 1 'app ANR following messaging ANR still fails'
run different emulator-5554 true "$messaging" 1 1 'different external ANR not treated as recovered'
run recover emulator-5554 true 'mCurrentFocus=Window{abc u0 Application Error: com.google.android.apps.messaging}' 1 0 'messaging crash dialog untouched'
run recover emulator-5554 true 'mCurrentFocus=Window{abc u0 Application Not Responding: com.google.android.apps.messaging.other}' 1 0 'lookalike package untouched'
run recover emulator-5554 true 'mCurrentFocus=Window{abc u0 Application Not Responding: com.android.systemui}' 1 0 'unknown external ANR untouched'
exit "$((failed != 0))"
