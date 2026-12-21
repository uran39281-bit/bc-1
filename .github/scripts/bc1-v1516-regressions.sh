#!/usr/bin/env bash
set -euo pipefail
export BC1_TEST_PACKAGE=com.blackice.bc1.preview60
root=BC-1/app/build
out=$root/reports/androidTests
mkdir -p "$out"
adb install -r "$root/outputs/apk/debug/app-debug.apk"
adb install -r "$root/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
python3 .github/scripts/bc1-v1516-apk-provenance.py installed
adb logcat -c
adb logcat -v threadtime >"$out/logcat.txt" 2>&1 &
logcat_pid=$!
trap 'kill "$logcat_pid" 2>/dev/null || true' EXIT
classes=()
for test in GradeControlsTest IceProjectTest EffectStackExportTest CanvasShapeExportTest FillExportTest FramingExportTest RangeOutputTest PhoneWorkspacePolishTest ControlAppearanceTest AccessibilityPolishTest MenuConsistencyTest LayerOrderUiTest EffectPreviewTest HomeBrowserTest ReleaseNotesTest; do
  classes+=("com.blackice.bc1.$test")
done
suite=$(IFS=,; echo "${classes[*]}")
adb shell am instrument -w -r -e class "$suite" "${BC1_TEST_PACKAGE}.test/androidx.test.runner.AndroidJUnitRunner" | tee "$out/instrumentation.txt"
bash .github/scripts/bc1-collect-qa.sh "$out/qa"
grep -E '^OK \([0-9]+ tests?\)' "$out/instrumentation.txt"
! grep -qE 'FAILURES!!!|INSTRUMENTATION_FAILED|Process crashed' "$out/instrumentation.txt"
