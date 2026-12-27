#!/usr/bin/env bash
set -euo pipefail
export BC1_TEST_PACKAGE=${BC1_TEST_PACKAGE:-com.blackice.bc1.preview}
case "$BC1_TEST_PACKAGE" in
  com.blackice.bc1.part2|com.blackice.bc1.preview59|com.blackice.bc1.preview|com.blackice.bc1.candidate) ;;
  *) echo 'Unsupported test package' >&2; exit 1 ;;
esac
bc1_record=.github/scripts/bc1-v1513-release-record.py
bc1_provenance=.github/scripts/bc1-v1513-apk-provenance.py
if [ "$BC1_TEST_PACKAGE" = com.blackice.bc1.preview59 ]; then
  bc1_record=.github/scripts/bc1-v1515-checks.py
  bc1_provenance=.github/scripts/bc1-v1515-apk-provenance.py
fi
bc1_editor=false
if [[ $BC1_TEST_PACKAGE == com.blackice.bc1.candidate || $BC1_TEST_PACKAGE == com.blackice.bc1.part2 ]]; then
  bc1_editor=true
  bc1_record=.github/scripts/bc1-v1516-checks.py
  bc1_provenance=.github/scripts/bc1-v1516-apk-provenance.py
fi
if [ "${BC1_USE_PREBUILT:-0}" != 1 ]; then
  bash .github/scripts/bc1-media-fixtures.sh
  bc1_variant=bc1SideBySide
  [ "$BC1_TEST_PACKAGE" != com.blackice.bc1.preview59 ] || bc1_variant=bc1Parallel59
  [ "$BC1_TEST_PACKAGE" != com.blackice.bc1.part2 ] || bc1_variant=bc1Part2
  [ "$BC1_TEST_PACKAGE" != com.blackice.bc1.candidate ] || bc1_variant=bc1Candidate
  ( cd BC-1; gradle --no-daemon "-P$bc1_variant" assembleDebug assembleDebugAndroidTest )
fi
mkdir -p BC-1/app/build/reports/androidTests
# Pull complete files after the instrumented process exits. A tar stream from run-as can end
# early while the emulator settles after display changes, silently truncating the evidence.
collect_qa() {
  bash .github/scripts/bc1-collect-qa.sh BC-1/app/build/reports/androidTests/qa
}
adb install -r BC-1/app/build/outputs/apk/debug/app-debug.apk
adb install -r BC-1/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
python3 "$bc1_provenance" installed
# Hosted emulators can display an unrelated Pixel Launcher ANR over the editor
# during a display-size change (run 50177070276, v142-wide-shapes.png).
# This is a disposable CI device, not an application setting. Keep real touch
# assertions and fail on any application ANR/crash even without a system dialog.
adb shell settings put global hide_error_dialogs 1
test "$(adb shell settings get global hide_error_dialogs | tr -d '\r')" = 1
adb logcat -b main -b system -b crash -b events -c
# Persist diagnostics while tests run: a dead emulator must not erase the original failure.
bc1_logcat_pid=
start_logcat() {
  adb logcat -b main -b system -b crash -b events -v threadtime > BC-1/app/build/reports/androidTests/logcat.txt 2>&1 &
  bc1_logcat_pid=$!
}
stop_logcat() {
  if [ -n "$bc1_logcat_pid" ]; then
    kill "$bc1_logcat_pid" 2>/dev/null || true
    wait "$bc1_logcat_pid" 2>/dev/null || true
    bc1_logcat_pid=
  fi
}
# Event records are independent of whether a crash/ANR dialog was displayed.
assert_no_app_process_failure() {
  local log="$1"
  if grep -E 'am_anr:|am_crash:|ANR in |Process: .*PID:' "$log" | grep -F "$BC1_TEST_PACKAGE"; then
    echo "BLACK ICE application crash/ANR recorded; qualification failed." >&2
    return 1
  fi
}
start_logcat
trap stop_logcat EXIT
# A split run uses independent clean emulators with the same signed APK. The
# verification job combines their evidence and applies the full native checks.
phase=${BC1_RUN_PHASE:-all}
shard=
case "$phase" in effects|catalog|workspace|video) shard=$phase; phase=full ;; all|preflight|full) ;; *) echo "Unknown device phase" >&2; exit 1 ;; esac
if [ "$phase" != full ]; then
# Reproduce the two reported phone Guardian warnings on actual native controls first.
# This scoped check supplements every existing qualification phase below.
mkdir -p BC-1/app/build/reports/androidTests/guardian-focused
bc1_guardian_failed=0
adb shell am instrument -w -r -e class com.blackice.bc1.UiGuardianPhoneRegressionTest "${BC1_TEST_PACKAGE}.test/androidx.test.runner.AndroidJUnitRunner" | tee BC-1/app/build/reports/androidTests/guardian-focused/instrumentation.txt || bc1_guardian_failed=1
if rg -q 'FAILURES!!!|INSTRUMENTATION_FAILED|Process crashed' BC-1/app/build/reports/androidTests/guardian-focused/instrumentation.txt; then bc1_guardian_failed=1; fi
python3 "$bc1_record" guardian-focused || bc1_guardian_failed=1
stop_logcat
mv BC-1/app/build/reports/androidTests/logcat.txt BC-1/app/build/reports/androidTests/guardian-focused/logcat.txt
assert_no_app_process_failure BC-1/app/build/reports/androidTests/guardian-focused/logcat.txt
if [ "$bc1_guardian_failed" != 0 ]; then
  bash .github/scripts/bc1-collect-qa.sh BC-1/app/build/reports/androidTests/guardian-focused/qa || true
  exit 1
fi
bash .github/scripts/bc1-collect-qa.sh BC-1/app/build/reports/androidTests/guardian-focused/qa
adb shell am force-stop "$BC1_TEST_PACKAGE"
adb shell pm clear --user 0 "$BC1_TEST_PACKAGE" | tee BC-1/app/build/reports/androidTests/guardian-focused/reset.txt
test "$(tr -d '\r' < BC-1/app/build/reports/androidTests/guardian-focused/reset.txt)" = Success
adb logcat -b main -b system -b crash -b events -c
start_logcat
# Exercise the two release blockers before longer phone, preflight and export phases.
# Keep their disposable data and evidence separate from every qualification phase.
mkdir -p BC-1/app/build/reports/androidTests/ui-focused
bc1_ui_focus_failed=0
adb shell am instrument -w -r -e class com.blackice.bc1.MenuConsistencyTest#rulersCollapsedCurvesAndSquareKeysWorkInBothWorkspaces,com.blackice.bc1.Workspace144Test#catalogIsInPlaceRestoresMediaAndSurvivesResize "${BC1_TEST_PACKAGE}.test/androidx.test.runner.AndroidJUnitRunner" | tee BC-1/app/build/reports/androidTests/ui-focused/instrumentation.txt || bc1_ui_focus_failed=1
python3 "$bc1_record" ui-focused || bc1_ui_focus_failed=1
stop_logcat
mv BC-1/app/build/reports/androidTests/logcat.txt BC-1/app/build/reports/androidTests/ui-focused/logcat.txt
assert_no_app_process_failure BC-1/app/build/reports/androidTests/ui-focused/logcat.txt
if [ "$bc1_ui_focus_failed" != 0 ]; then
  bash .github/scripts/bc1-collect-qa.sh BC-1/app/build/reports/androidTests/ui-focused/qa || true
  exit 1
fi
bash .github/scripts/bc1-collect-qa.sh BC-1/app/build/reports/androidTests/ui-focused/qa
adb shell am force-stop "$BC1_TEST_PACKAGE"
adb shell pm clear --user 0 "$BC1_TEST_PACKAGE" | tee BC-1/app/build/reports/androidTests/ui-focused/reset.txt
test "$(tr -d '\r' < BC-1/app/build/reports/androidTests/ui-focused/reset.txt)" = Success
adb logcat -b main -b system -b crash -b events -c
start_logcat
# Stop before the longer preflight/export phases if the current phone input/geometry
# regression fails. Its evidence and project store cannot satisfy a later phase.
mkdir -p BC-1/app/build/reports/androidTests/phone-focused
bc1_phone_focus_failed=0
adb shell am instrument -w -r -e class com.blackice.bc1.PhoneWorkspacePolishTest "${BC1_TEST_PACKAGE}.test/androidx.test.runner.AndroidJUnitRunner" | tee BC-1/app/build/reports/androidTests/phone-focused/instrumentation.txt || bc1_phone_focus_failed=1
python3 "$bc1_record" phone-focused || bc1_phone_focus_failed=1
stop_logcat
mv BC-1/app/build/reports/androidTests/logcat.txt BC-1/app/build/reports/androidTests/phone-focused/logcat.txt
assert_no_app_process_failure BC-1/app/build/reports/androidTests/phone-focused/logcat.txt
if [ "$bc1_phone_focus_failed" != 0 ]; then
  bash .github/scripts/bc1-collect-qa.sh BC-1/app/build/reports/androidTests/phone-focused/qa || true
  exit 1
fi
bash .github/scripts/bc1-collect-qa.sh BC-1/app/build/reports/androidTests/phone-focused/qa
adb shell am force-stop "$BC1_TEST_PACKAGE"
adb shell pm clear --user 0 "$BC1_TEST_PACKAGE" | tee BC-1/app/build/reports/androidTests/phone-focused/reset.txt
test "$(tr -d '\r' < BC-1/app/build/reports/androidTests/phone-focused/reset.txt)" = Success
adb logcat -b main -b system -b crash -b events -c
start_logcat
# Check startup, diagnostics, input and inspector flows before the full export suite.
# Repeat the two corrected visual regressions here so they fail before the long export suite.
# This supplements, rather than replaces, the full instrumentation run below.
adb shell am instrument -w -r -e class com.blackice.bc1.MenuConsistencyTest#rulersCollapsedCurvesAndSquareKeysWorkInBothWorkspaces,com.blackice.bc1.Workspace144Test#catalogIsInPlaceRestoresMediaAndSurvivesResize,com.blackice.bc1.UiGuardianPhoneRegressionTest,com.blackice.bc1.DesktopHeaderTest,com.blackice.bc1.ControlAppearanceTest,com.blackice.bc1.AccessibilityPolishTest,com.blackice.bc1.UiContinuationTest,com.blackice.bc1.ReleaseNotesTest,com.blackice.bc1.engine.IceLiteStartupTest,com.blackice.bc1.ExportDiagnosticsUiTest,com.blackice.bc1.VideoEditorTest#missingMediaRecordsRedactedCauseAndNextExportRecovers,com.blackice.bc1.InputMappingTest,com.blackice.bc1.CatalogLayoutTest,com.blackice.bc1.DynamicWorkspaceVisualTest,com.blackice.bc1.PhoneWorkspacePolishTest,com.blackice.bc1.TemplateConsistencyTest,com.blackice.bc1.ImportMediaSelectionTest,com.blackice.bc1.DeviceFilesImportTest,com.blackice.bc1.MediaPoolImportTest,com.blackice.bc1.LayerOrderUiTest,com.blackice.bc1.EffectPreviewTest,com.blackice.bc1.PlaybackButtonTest,com.blackice.bc1.InspectorControlsTest,com.blackice.bc1.PhoneDiagnosticsUpdateTest,com.blackice.bc1.TracePressureTest,com.blackice.bc1.FootageWorkspaceTest,com.blackice.bc1.PhoneMediaSpaceTest,com.blackice.bc1.PreviewProxyTest#media3CancellationRetiresBeforeStartingLatestReplacement,com.blackice.bc1.PreviewProxyTest#media3CancellationRequeuesUnchangedProjectAfterRetirement,com.blackice.bc1.TimelineInteractionTest,com.blackice.bc1.TransformControlsTest "${BC1_TEST_PACKAGE}.test/androidx.test.runner.AndroidJUnitRunner" | tee BC-1/app/build/reports/androidTests/inspector-preflight.txt
if rg 'FAILURES!!!|INSTRUMENTATION_FAILED|Process crashed' BC-1/app/build/reports/androidTests/inspector-preflight.txt; then
  collect_qa || true
  exit 1
fi
rg '^OK \([0-9]+ tests?\)' BC-1/app/build/reports/androidTests/inspector-preflight.txt
# Each phase starts from its own disposable project store. Keep preflight evidence separate:
# its exported files must never satisfy a missing output from the full regression suite.
stop_logcat
mkdir -p BC-1/app/build/reports/androidTests/preflight
mv BC-1/app/build/reports/androidTests/logcat.txt BC-1/app/build/reports/androidTests/preflight/logcat.txt
assert_no_app_process_failure BC-1/app/build/reports/androidTests/preflight/logcat.txt
bash .github/scripts/bc1-collect-qa.sh BC-1/app/build/reports/androidTests/preflight/qa
python3 "$bc1_record" matrix BC-1/app/build/reports/androidTests/preflight/qa | tee BC-1/app/build/reports/androidTests/preflight/presentation-validation.txt
adb shell am force-stop "$BC1_TEST_PACKAGE"
adb shell pm clear --user 0 "$BC1_TEST_PACKAGE" | tee BC-1/app/build/reports/androidTests/preflight/reset.txt
test "$(tr -d '\r' < BC-1/app/build/reports/androidTests/preflight/reset.txt)" = Success
if [ "$phase" = preflight ]; then
  trap - EXIT
  exit 0
fi
# QA collection can restart adbd, so start a fresh log reader after collection and reset.
adb logcat -b main -b system -b crash -b events -c
start_logcat
fi
# The hosted API 35 image advertises sys.boot_completed before the boot
# broadcasts finish. Runs 583 and 603 lost Codec2 buffers during that window.
# Wait outside instrumentation, without replaying tests or changing export clocks.
device_failed=0
catalog_ci=false
if [[ $bc1_editor == true && $shard == catalog && ${GITHUB_ACTIONS:-} == true ]]; then
  catalog_ci=true
fi
if [[ $bc1_editor == true && ( $shard == video || $catalog_ci == true ) ]]; then
  if ! timeout 90s adb shell am wait-for-broadcast-barrier; then
    echo "$shard startup broadcast barrier failed; retaining failure and running all tests" >&2
    device_failed=1
  fi
  boot_options=()
  if [[ $shard == video && ${GITHUB_ACTIONS:-} == true ]]; then
    boot_options+=(--include-gms-config)
  fi
  if ! python3 .github/scripts/bc1-media-boot.py BC-1/app/build/reports/androidTests/logcat.txt "${boot_options[@]}"; then
    echo "$shard startup probe failed; retaining failure and running all tests" >&2
    device_failed=1
  fi
fi
filters=()
if [ -n "$shard" ]; then
  classes=$(python3 .github/scripts/bc1-v1516-shards.py list "$shard")
  filters=(-e class "$classes")
fi
out=BC-1/app/build/reports/androidTests
# Run 604 lost input focus to a Pixel Launcher ANR before the first catalog
# assertion. A resize can bring it back, so also watch during instrumentation.
stop_catalog_watch() {
  touch "$watch_dir/stop"
  if ! wait "$watch_pid"; then
    echo "Catalog window monitor failed. See window-catalog-watch.txt" >&2
    device_failed=1
  fi
  rm -f "$watch_dir/stop"
  rmdir "$watch_dir"
}
if $catalog_ci; then
  timeout 15s adb shell input keyevent KEYCODE_WAKEUP || device_failed=1
  timeout 15s adb shell wm dismiss-keyguard || device_failed=1
  timeout 60s bash .github/scripts/bc1-recover-launcher.sh "$out/window-before-catalog.txt" || device_failed=1
  watch_dir=$(mktemp -d)
  bash .github/scripts/bc1-recover-launcher.sh --watch "$out/window-catalog-watch.txt" "$watch_dir/stop" &
  watch_pid=$!
  trap 'stop_catalog_watch; stop_logcat' EXIT
fi
instrumentation="$out/instrumentation.txt"
instrumentation_status=(0 0)
adb shell am instrument -w -r "${filters[@]}" "${BC1_TEST_PACKAGE}.test/androidx.test.runner.AndroidJUnitRunner" | tee "$instrumentation" || {
  instrumentation_status=("${PIPESTATUS[@]}")
  printf 'Android instrumentation stream failed (adb exit %s, tee exit %s).\n' "${instrumentation_status[@]}" >&2
  device_failed=1
}
if $catalog_ci; then
  trap stop_logcat EXIT
  stop_catalog_watch
fi
stop_logcat
trap - EXIT
# Artifacts are not always retrievable, so surface export failures directly in the job log.
rg -n -A40 'BC1Export\b|MuxerException|Muxer error' BC-1/app/build/reports/androidTests/logcat.txt | rg -v 'WindowManager|SplashScreen|TopTaskTracker|OptProp' | head -150 || true
# Preview player lifecycle and errors (PreviewScrubTest and friends), also kept as a separate report.
rg -n 'BC1Preview|VideoFrameProcessingException|ExoPlaybackException|PlaybackException|CompositionPlayer.*(rror|xception)' BC-1/app/build/reports/androidTests/logcat.txt > BC-1/app/build/reports/androidTests/preview-log.txt || true
echo "Preview log: $(wc -l < BC-1/app/build/reports/androidTests/preview-log.txt) lines (errors and lifecycle first, then the last seeks)"
rg -v ' D BC1Preview' BC-1/app/build/reports/androidTests/preview-log.txt | head -120 || true
rg ' D BC1Preview' BC-1/app/build/reports/androidTests/preview-log.txt | tail -60 || true
collect_qa
# Repeat the instrumentation failure summary last, so it is visible at the end of the job log.
sed -n '/^There w\(as\|ere\) [0-9]* failure/,/^FAILURES!!!/p' "$instrumentation" | head -120 || true
if rg 'FAILURES!!!|INSTRUMENTATION_FAILED|Process crashed' "$instrumentation"; then exit 1; fi
if ! rg '^OK \([0-9]+ tests?\)' "$instrumentation"; then
  printf 'Android instrumentation ended without a success result (adb exit %s, tee exit %s).\n' "${instrumentation_status[@]}" >&2
  exit 1
fi
assert_no_app_process_failure BC-1/app/build/reports/androidTests/logcat.txt

if [ -n "$shard" ]; then
  python3 .github/scripts/bc1-v1516-shards.py check "$shard" BC-1/app/build/reports/androidTests/instrumentation.txt
  exit "$device_failed"
fi
test "$device_failed" = 0
bash .github/scripts/bc1-export-checks.sh

# Validate the complete retained catalog/workspace and new phone/import evidence.
if [ "$phase" = all ]; then python3 "$bc1_record" native; fi
python3 "$bc1_record" matrix
