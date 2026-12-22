#!/usr/bin/env bash
# Install just the separate review variant on the CI emulator. Save proof for that APK.
set -euo pipefail
pkg=com.blackice.bc1.sync59
base=BC-1/app/build/outputs/apk
mkdir -p sync-results
adb install -r -t "$base/debug/app-debug.apk"
adb install -r -t "$base/androidTest/debug/app-debug-androidTest.apk"
path=$(adb shell pm path "$pkg" | sed -n 's/^package://p' | tr -d '\r')
test -n "$path"
adb exec-out cat "$path" > installed-sync.apk
cmp "$base/debug/app-debug.apk" installed-sync.apk
sha256sum installed-sync.apk > sync-results/installed.sha256
collect_sync_evidence() {
  adb logcat -d -s BC1Export TransitionQC > sync-results/export.log || true
  for engine in ice media3; do
    name="transition3-service-$engine.mp4"
    if adb shell run-as "$pkg" ls "files/qa/$name" >/dev/null; then
      adb exec-out run-as "$pkg" cat "files/qa/$name" > "sync-results/$name"
    fi
  done
}
# Preserve the ICE Lite result even if a later compatibility export fails.
trap collect_sync_evidence EXIT
suite=com.blackice.bc1.VideoEditorTest
adb shell am instrument -w -r -e class "$suite#trimmedAacDecoderPreservesFirstSamples,$suite#foregroundTransitionThreeExportsBothEngines" "$pkg.test/androidx.test.runner.AndroidJUnitRunner" | tee sync-results/instrumentation.txt
grep -q 'OK (2 tests)' sync-results/instrumentation.txt
collect_sync_evidence
trap - EXIT
test -s sync-results/transition3-service-ice.mp4
test -s sync-results/transition3-service-media3.mp4
