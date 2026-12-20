#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/.github/scripts" "$work/bin"
cp "$here/bc1-monitored-instrument.sh" "$here/bc1-recover-launcher.sh" "$work/.github/scripts/"
cat > "$work/bin/adb" <<'MOCK'
#!/usr/bin/env bash
set -eu
case "$*" in
  'get-serialno') echo "$SERIAL";;
  'shell dumpsys window') cat "$STATE";;
  'shell am force-stop --user 0 com.google.android.apps.nexuslauncher')
    echo stop >> "$CALLS"
    echo 'mCurrentFocus=Window{abc u0 com.blackice.bc1.preview59/.EditorActivity}' > "$STATE";;
  'shell am instrument -w -r -e class exact.Suite exact.Runner')
    echo instrument >> "$CALLS"
    /bin/sleep .1
    case "$MODE" in
      launcher|failure|physical) echo 'mCurrentFocus=Window{abc u0 Application Not Responding: com.google.android.apps.nexuslauncher}' > "$STATE";;
      app) echo 'mCurrentFocus=Window{abc u0 Application Not Responding: com.blackice.bc1.preview59}' > "$STATE";;
    esac
    /bin/sleep .5
    if [[ $MODE == failure || ( $MODE == launcher && $(cat "$STATE") == *'Not Responding'* ) ]]; then exit 1; fi
    echo 'OK (1 test)' ;;
  *) exit 3;;
esac
MOCK
printf '#!/bin/bash\nexec /bin/sleep .02\n' > "$work/bin/sleep"
chmod +x "$work/bin/"*
export PATH="$work/bin:$PATH" GITHUB_ACTIONS=true STATE="$work/state" CALLS="$work/calls"
cd "$work"
failed=0
run() {
  export MODE=$1 SERIAL=$2 GITHUB_ACTIONS=$3
  : > "$CALLS"
  echo 'mCurrentFocus=Window{abc u0 com.blackice.bc1.preview59/.EditorActivity}' > "$STATE"
  local rc=0 stops instruments
  bash .github/scripts/bc1-monitored-instrument.sh "logs/$MODE" -w -r -e class exact.Suite exact.Runner > "$work/run.log" 2>&1 || rc=$?
  stops=$(grep -c '^stop$' "$CALLS" || true)
  instruments=$(grep -c '^instrument$' "$CALLS" || true)
  if [[ $rc == "$4" && $stops == "$5" && $instruments == 1 ]]; then echo "PASS $1"; else echo "FAIL $1 rc=$rc stops=$stops instruments=$instruments"; failed=$((failed+1)); fi
}
run launcher emulator-5554 true 0 1
run failure emulator-5554 true 1 1
run app emulator-5554 true 1 0
run healthy emulator-5554 true 0 0
run physical physical-phone true 0 0
run physical emulator-5554 false 0 0
exit "$((failed != 0))"
