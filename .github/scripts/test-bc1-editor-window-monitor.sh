#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/.github/scripts" "$work/bin"
cp "$here/bc1-v1515-regressions.sh" "$here/bc1-recover-launcher.sh" "$work/.github/scripts/"
printf '#!/bin/bash\nexit 0\n' > "$work/.github/scripts/bc1-collect-qa.sh"
printf '#!/bin/bash\nexit 0\n' > "$work/bin/python3"
cat > "$work/bin/adb" <<'MOCK'
#!/usr/bin/env bash
set -eu
case "$*" in
  'get-serialno') echo "$SERIAL";;
  'shell dumpsys window')
    focus=$(cat "$STATE")
    printf '%s\n' "$focus"
    if [[ $focus == *'Application Not Responding:'* ]]; then touch "$STATE.observed"; fi;;
  'shell am force-stop --user 0 com.google.android.apps.nexuslauncher')
    echo stop >> "$CALLS"
    echo 'mCurrentFocus=Window{abc u0 com.blackice.bc1.preview60/.EditorActivity}' > "$STATE";;
  'logcat '*'-v threadtime')
    if [[ $MODE == crash ]]; then echo 'am_crash: com.blackice.bc1.preview60'; fi
    exec /bin/sleep 60;;
  'shell am instrument '*)
    echo instrument >> "$CALLS"
    /bin/sleep .1
    case "$MODE" in
      launcher|testfailure|physical) echo 'mCurrentFocus=Window{abc u0 Application Not Responding: com.google.android.apps.nexuslauncher}' > "$STATE";;
      app) echo 'mCurrentFocus=Window{abc u0 Application Not Responding: com.blackice.bc1.preview60}' > "$STATE";;
    esac
    # Wait for the monitor's actual response, even on a busy CI worker.
    if [[ $MODE == launcher || $MODE == testfailure || $MODE == app ]]; then
      for ((i=0; i<500; i++)); do
        if [[ $MODE == app ]]; then
          [[ ! -e "$STATE.observed" ]] || break
        elif grep -qx stop "$CALLS" && grep -q 'EditorActivity' "$STATE"; then
          break
        fi
        /bin/sleep .02
      done
      if (( i == 500 )); then touch "$STATE.timeout"; exit 1; fi
    else
      /bin/sleep .5
    fi
    if [[ $MODE == testfailure || ( $MODE == launcher && $(cat "$STATE") == *'Not Responding'* ) ]]; then echo 'FAILURES!!!'; else echo 'OK (44 tests)'; fi;;
  'install '*|'logcat '*) :;;
  *) exit 3;;
esac
MOCK
# Compress only the monitor/recovery sleeps in this mock; instrument uses real sleep.
printf '#!/bin/bash\nexec /bin/sleep .02\n' > "$work/bin/sleep"
chmod +x "$work/bin/"*
export PATH="$work/bin:$PATH" GITHUB_ACTIONS=true STATE="$work/state" CALLS="$work/calls"
cd "$work"
failed=0
run() {
  export MODE=$1 SERIAL=$2
  rm -f "$STATE.observed" "$STATE.timeout"
  rm -rf BC-1; : > "$CALLS"
  echo 'mCurrentFocus=Window{abc u0 com.blackice.bc1.preview60/.EditorActivity}' > "$STATE"
  local rc=0 stops instruments
  bash .github/scripts/bc1-v1515-regressions.sh > "$work/run.log" 2>&1 || rc=$?
  stops=$(grep -c '^stop$' "$CALLS" || true)
  instruments=$(grep -c '^instrument$' "$CALLS" || true)
  if [[ $rc == "$3" && $stops == "$4" && $instruments == 1 && ! -e "$STATE.timeout" ]]; then echo "PASS $1"; else echo "FAIL $1 rc=$rc stops=$stops instruments=$instruments"; failed=$((failed+1)); fi
}
run launcher emulator-5554 0 1
run testfailure emulator-5554 1 1
run app emulator-5554 1 0
run crash emulator-5554 1 0
run healthy emulator-5554 0 0
run physical physical-phone 0 0
exit "$((failed != 0))"
