#!/usr/bin/env bash
# Exercise the actual full-native dispatch block without a device or Gradle build.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/.github/scripts" "$work/bin"
cp "$here/bc1-monitored-instrument.sh" "$here/bc1-recover-launcher.sh" "$work/.github/scripts/"
# Keep this tied to the production command, including pipefail and failure propagation.
sed -n '/^bc1_native_failed=0$/,/^stop_logcat$/{ /^stop_logcat$/d; p; }' "$here/bc1-device-checks.sh" > "$work/dispatch"
grep -q '^bc1_native_failed=0$' "$work/dispatch"
cat > "$work/bin/adb" <<'MOCK'
#!/usr/bin/env bash
set -eu
case "$*" in
  'get-serialno') echo "$SERIAL";;
  'shell dumpsys window') cat "$STATE";;
  'shell am force-stop --user 0 com.google.android.apps.nexuslauncher')
    echo stop >> "$CALLS"
    echo 'mCurrentFocus=Window{abc u0 com.blackice.bc1.preview60/.EditorActivity}' > "$STATE";;
  'shell am instrument -w -r -e class exact.Suite com.blackice.bc1.preview60.test/androidx.test.runner.AndroidJUnitRunner')
    echo instrument >> "$CALLS"
    /bin/sleep .1
    case "$MODE" in
      launcher|failure|physical) echo 'mCurrentFocus=Window{abc u0 Application Not Responding: com.google.android.apps.nexuslauncher}' > "$STATE";;
      app) echo 'mCurrentFocus=Window{abc u0 Application Not Responding: com.blackice.bc1.preview60}' > "$STATE";;
    esac
    /bin/sleep .5
    if [[ $MODE == failure || ( $MODE == launcher && $(cat "$STATE") == *'Not Responding'* ) ]]; then exit 1; fi
    echo 'OK (1 test)' ;;
  *) exit 3;;
esac
MOCK
printf '#!/bin/bash\nexec /bin/sleep .02\n' > "$work/bin/sleep"
chmod +x "$work/bin/"*
export PATH="$work/bin:$PATH" GITHUB_ACTIONS=true STATE="$work/state" CALLS="$work/calls" BC1_TEST_PACKAGE=com.blackice.bc1.preview60
cd "$work"
failed=0
run() {
  local shard=$1; export MODE=$2 SERIAL=$3
  local filters=(-e class exact.Suite)
  rm -rf BC-1; mkdir -p BC-1/app/build/reports/androidTests
  : > "$CALLS"
  echo 'mCurrentFocus=Window{abc u0 com.blackice.bc1.preview60/.EditorActivity}' > "$STATE"
  source "$work/dispatch" > "$work/run.log" 2>&1
  local stops instruments
  stops=$(grep -c '^stop$' "$CALLS" || true)
  instruments=$(grep -c '^instrument$' "$CALLS" || true)
  if [[ $bc1_native_failed == "$4" && $stops == "$5" && $instruments == 1 ]]; then
    echo "PASS $shard/$MODE/$SERIAL"
  else
    echo "FAIL $shard/$MODE/$SERIAL rc=$bc1_native_failed stops=$stops instruments=$instruments"
    failed=$((failed+1))
  fi
}
run workspace launcher emulator-5554 0 1
run workspace failure emulator-5554 1 1
run workspace app emulator-5554 1 0
run workspace healthy emulator-5554 0 0
run workspace physical physical-phone 0 0
run catalog launcher emulator-5554 0 1
# Do not introduce polling overhead into timing-sensitive video/effects shards.
run video launcher emulator-5554 1 0
run effects launcher emulator-5554 1 0
exit "$((failed != 0))"
