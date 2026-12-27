#!/usr/bin/env bash
set -euo pipefail
export BC1_TEST_PACKAGE=com.blackice.bc1.candidate
root=BC-1/app/build
out=$root/reports/androidTests
mkdir -p "$out"
adb install -r "$root/outputs/apk/debug/app-debug.apk"
adb install -r "$root/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
python3 .github/scripts/bc1-v1516-apk-provenance.py installed
adb logcat -b main -b system -b crash -b events -c
adb logcat -b main -b system -b crash -b events -v threadtime >"$out/logcat.txt" 2>&1 &
logcat_pid=$!
watch_dir=$(mktemp -d)
watch_pid=
cleanup() {
  touch "$watch_dir/stop"
  if [[ -n $watch_pid ]]; then wait "$watch_pid" || true; fi
  kill "$logcat_pid" 2>/dev/null || true
  wait "$logcat_pid" 2>/dev/null || true
  rm -rf "$watch_dir"
}
trap cleanup EXIT
# Keep real system dialogs enabled. Recovery is restricted to the exact external
# launcher/messaging ANR on the disposable emulator, not the app under test.
bash .github/scripts/bc1-recover-launcher.sh "$out/window-before-editor.txt"
bash .github/scripts/bc1-recover-launcher.sh --watch "$out/window-editor-watch.txt" "$watch_dir/stop" &
watch_pid=$!
classes=()
for test in GradeControlsTest IceProjectTest EffectStackExportTest CanvasShapeExportTest FillExportTest FramingExportTest RangeOutputTest PhoneWorkspacePolishTest ControlAppearanceTest AccessibilityPolishTest MenuConsistencyTest LayerOrderUiTest EffectPreviewTest HomeBrowserTest ReleaseNotesTest; do
  classes+=("com.blackice.bc1.$test")
done
suite=$(IFS=,; echo "${classes[*]}")
instrument_status=0
adb shell am instrument -w -r -e class "$suite" "${BC1_TEST_PACKAGE}.test/androidx.test.runner.AndroidJUnitRunner" | tee "$out/instrumentation.txt" || instrument_status=$?
touch "$watch_dir/stop"
watch_status=0
wait "$watch_pid" || watch_status=$?
watch_pid=
kill "$logcat_pid" 2>/dev/null || true
wait "$logcat_pid" 2>/dev/null || true
bash .github/scripts/bc1-collect-qa.sh "$out/qa"
if grep -E 'am_anr:|am_crash:|ANR in |Process: .*PID:' "$out/logcat.txt" | grep -F "$BC1_TEST_PACKAGE"; then
  echo 'BLACK ICE application crash/ANR recorded; qualification failed.' >&2
  exit 1
fi
test "$instrument_status" = 0
test "$watch_status" = 0
grep -E '^OK \([0-9]+ tests?\)' "$out/instrumentation.txt"
grep -qx 'INSTRUMENTATION_CODE: -1' "$out/instrumentation.txt"
! grep -qE 'FAILURES!!!|INSTRUMENTATION_FAILED|Process crashed' "$out/instrumentation.txt"
