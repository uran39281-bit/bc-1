#!/usr/bin/env bash
set -euo pipefail
export BC1_TEST_PACKAGE=com.blackice.bc1.preview59
root=BC-1/app/build
out=$root/reports/androidTests
mkdir -p "$out"
adb install -r "$root/outputs/apk/debug/app-debug.apk"
adb install -r "$root/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
python3 .github/scripts/bc1-v1515-apk-provenance.py installed
adb logcat -b main -b system -b crash -b events -c
adb logcat -b main -b system -b crash -b events -v threadtime >"$out/logcat.txt" 2>&1 &
logcat_pid=$!
monitor_pid=
stop="$out/window-monitor.stop"
rm -f "$stop"
cleanup() {
  touch "$stop"
  if [ -n "$monitor_pid" ]; then wait "$monitor_pid" || true; fi
  kill "$logcat_pid" 2>/dev/null || true
  wait "$logcat_pid" 2>/dev/null || true
}
trap cleanup EXIT
# Run 441: Pixel Launcher ANR appeared DURING the suite (create-dialog-diagnostic.png).
# Keep all actual native assertions, never retry a failed test or suppress dialogs.
monitor_windows() {
  local n=0
  while [ ! -e "$stop" ]; do
    timeout 30s bash .github/scripts/bc1-recover-launcher.sh "$out/window-monitor-$n.txt" || return 1
    n=$((n+1))
    sleep 2
  done
}
failed=0
if [[ ${GITHUB_ACTIONS:-} == true && $(adb get-serialno) =~ ^emulator-[0-9]+$ ]]; then
  monitor_windows >"$out/window-monitor.log" 2>&1 &
  monitor_pid=$!
fi
classes=()
for test in GradeControlsTest IceProjectTest EffectStackExportTest CanvasShapeExportTest FillExportTest FramingExportTest RangeOutputTest PhoneWorkspacePolishTest ControlAppearanceTest AccessibilityPolishTest MenuConsistencyTest LayerOrderUiTest EffectPreviewTest HomeBrowserTest ReleaseNotesTest; do
  classes+=("com.blackice.bc1.$test")
done
suite=$(IFS=,; echo "${classes[*]}")
adb shell am instrument -w -r -e class "$suite" "${BC1_TEST_PACKAGE}.test/androidx.test.runner.AndroidJUnitRunner" | tee "$out/instrumentation.txt" || failed=1
touch "$stop"
if [ -n "$monitor_pid" ]; then wait "$monitor_pid" || failed=1; monitor_pid=; fi
kill "$logcat_pid" 2>/dev/null || true
wait "$logcat_pid" 2>/dev/null || true
bash .github/scripts/bc1-collect-qa.sh "$out/qa" || failed=1
grep -E '^OK \([0-9]+ tests?\)' "$out/instrumentation.txt" || failed=1
if grep -qE 'FAILURES!!!|INSTRUMENTATION_FAILED|Process crashed' "$out/instrumentation.txt"; then failed=1; fi
if grep -E 'am_anr:|am_crash:|ANR in |Process: .*PID:' "$out/logcat.txt" | grep -F "$BC1_TEST_PACKAGE"; then failed=1; fi
exit "$failed"
