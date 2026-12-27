#!/usr/bin/env bash
set -euo pipefail
export BC1_TEST_PACKAGE=com.blackice.bc1.candidate
out=BC-1/app/build/reports/androidTests
mkdir -p "$out"
# Isolated worker only. The runner default 320x640 screen yields a 149x84
# player, too small for the unscaled 160x90 minimum sampling grid.
adb shell wm size 720x1280
adb shell wm density 320
adb shell wm size | tee "$out/display.txt"
adb shell wm density | tee -a "$out/display.txt"
grep -q '720x1280' "$out/display.txt"
adb install -r BC-1/app/build/outputs/apk/debug/app-debug.apk
adb install -r BC-1/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
python3 .github/scripts/bc1-v1516-apk-provenance.py installed
adb logcat -b main -b system -b crash -b events -c
# Start one stream, preserving earlier evidence on any bounded restart.
: >"$out/media-log.txt"
start_logger() {
  adb logcat -b main -b system -b crash -b events -v threadtime 'MediaQC:I' 'am_anr:I' 'am_crash:I' 'AndroidRuntime:E' '*:W' >>"$out/media-log.txt" 2>&1 &
  logger_pid=$!
}
start_logger
trap 'kill "$logger_pid" 2>/dev/null || true' EXIT
batches=$(python3 .github/scripts/bc1-media-cases.py batches "$MEDIA_SHARD")
failed=0
# A transport failure must not make errexit abandon the remaining batches.
# Bound reconnects; do not replay a failed instrumentation batch or erase evidence.
ensure_device_online() {
  if [ "$(timeout 10s adb get-state 2>/dev/null)" = device ]; then return 0; fi
  echo "ADB transport unavailable; waiting for device" >&2
  timeout 45s adb wait-for-device && [ "$(timeout 10s adb get-state 2>/dev/null)" = device ]
}
# A lost log stream is still a qualification failure. After reconnecting,
# resume collection before the next test, not just at final shutdown. Never
# clear the buffers again: a restart may replay retained entries, and the
# intervening gap cannot be proven complete. At most one attempt per boundary.
check_logger() {
  if kill -0 "$logger_pid" 2>/dev/null; then return 0; fi
  local status=0
  wait "$logger_pid" || status=$?
  echo "Media logcat exited (exit $status); crash evidence incomplete; restarting for diagnostics" >&2
  failed=1
  echo "--- Media logcat discontinuity (exit $status); retained buffer entries may repeat ---" >>"$out/media-log.txt"
  start_logger
}
# In runs 523, 525, 526 and 528, 41 of 79 failures landed in the
# first six cases per worker. Let Android's startup traffic settle once,
# before instrumentation. Keep the original clocks and every batch.
if ! python3 .github/scripts/bc1-media-boot.py "$out/media-log.txt"; then
  echo "Startup probe failed; retaining failure and running all media cases" >&2
  failed=1
fi
prepare_window() {
  local label=$1
  # This is a disposable synthetic emulator. Ensure it is awake and unlocked
  # before instrumentation starts; preserve the real focus/visibility checks.
  if ! ensure_device_online ||
      ! timeout 15s adb shell svc power stayon true ||
      ! timeout 15s adb shell input keyevent KEYCODE_WAKEUP ||
      ! timeout 15s adb shell wm dismiss-keyguard ||
      ! bash .github/scripts/bc1-recover-launcher.sh "$out/window-before-$label.txt"; then
    echo "Window preparation failed; still execute and retain every planned case" >&2
    failed=1
  fi
  check_logger
}
for ((batch=0; batch<batches; batch++)); do
  echo "Running media shard $MEDIA_SHARD batch $batch"
  prepare_window "$batch"
  if ! timeout 850s adb shell am instrument -w -r -e class com.blackice.bc1.FullMediaTest \
      -e mediaShard "$MEDIA_SHARD" -e mediaBatch "$batch" \
      "$BC1_TEST_PACKAGE.test/androidx.test.runner.AndroidJUnitRunner" | tee "$out/batch-$batch.txt"; then
    failed=1
    if ! ensure_device_online || ! timeout 15s adb shell am force-stop "$BC1_TEST_PACKAGE"; then
      echo "Could not stop failed batch $batch; retaining failure and attempting remaining batches" >&2
    fi
  fi
done
# Extra independent identity probe; no baseline case is replaced or omitted.
if [ "$MEDIA_SHARD" = 0 ]; then
  prepare_window frame-identity
  if ! timeout 180s adb shell am instrument -w -r -e class com.blackice.bc1.FrameIdPlaybackTest \
      "$BC1_TEST_PACKAGE.test/androidx.test.runner.AndroidJUnitRunner" | tee "$out/frame-identity.txt"; then
    failed=1
  fi
  if ! grep -q 'OK (1 test)' "$out/frame-identity.txt"; then
    failed=1
  fi
fi
# A disconnected or prematurely terminated log stream cannot prove the
# absence of crashes, ANRs or late renderer teardown warnings. Preserve all
# batch/evidence collection but fail the shard even if instrumentation passed.
if ! kill "$logger_pid" 2>/dev/null; then
  echo "Media logcat exited before runner shutdown; crash evidence incomplete" >&2
  failed=1
fi
logger_status=0
wait "$logger_pid" || logger_status=$?
# A normal shutdown is either SIGTERM (128+15) or a graceful exit.
if [ "$logger_status" -ne 143 ] && [ "$logger_status" -ne 0 ]; then
  echo "Media logcat failed (exit $logger_status); crash evidence incomplete" >&2
  failed=1
fi
trap - EXIT
grep -F MediaQC "$out/media-log.txt" || true
# Instrumentation can report success even when a late TextureView destroy
# posts to a stopped preview renderer. Count only our own MessageQueue stacks.
late_destroy=$(awk '/W MessageQueue *:.*at com\.blackice\.bc1\.engine\.bc\.LivePreview\.onSurfaceTextureDestroyed\(/ {n++} END {print n+0}' "$out/media-log.txt")
echo "LivePreview destroy posts to stopped renderer: $late_destroy"
if [ "$late_destroy" -ne 0 ]; then failed=1; fi
if grep -E 'am_anr:|am_crash:|ANR in |Process: .*PID:' "$out/media-log.txt" | grep -F "$BC1_TEST_PACKAGE"; then
  failed=1
fi
if ! ensure_device_online || ! bash .github/scripts/bc1-collect-qa.sh "$out/qa"; then
  echo "Device evidence collection failed; retaining failure and running host checks" >&2
  failed=1
fi
if [ "$MEDIA_SHARD" = 0 ]; then
  if ! python3 .github/scripts/test-bc1-frame-id-check.py; then failed=1; fi
  if ! python3 .github/scripts/test_fractional_frame_identity.py; then failed=1; fi
  if ! python3 .github/scripts/bc1-frame-id-check.py "$out/qa/diagnostics/frame-identity"; then failed=1; fi
  if ! python3 .github/scripts/bc1-frame-id-check.py "$out/qa/diagnostics/frame-identity-fractional" 99; then failed=1; fi
fi
if ! python3 .github/scripts/bc1-media-cases.py collect "$MEDIA_SHARD"; then failed=1; fi
exit "$failed"
