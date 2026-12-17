#!/usr/bin/env bash
set -euo pipefail
export BC1_TEST_PACKAGE=${BC1_TEST_PACKAGE:-com.blackice.bc1.preview}
case "$BC1_TEST_PACKAGE" in
  com.blackice.bc1.preview59|com.blackice.bc1.preview|com.blackice.bc1.candidate) ;;
  *) echo 'Unsupported test package' >&2; exit 1 ;;
esac
bc1_record=.github/scripts/bc1-v1513-release-record.py
bc1_provenance=.github/scripts/bc1-v1513-apk-provenance.py
if [ "$BC1_TEST_PACKAGE" = com.blackice.bc1.preview59 ]; then
  bc1_record=.github/scripts/bc1-v1515-checks.py
  bc1_provenance=.github/scripts/bc1-v1515-apk-provenance.py
fi
if [ "${BC1_USE_PREBUILT:-0}" != 1 ]; then
  bash .github/scripts/bc1-media-fixtures.sh
  bc1_variant=bc1SideBySide
  [ "$BC1_TEST_PACKAGE" != com.blackice.bc1.preview59 ] || bc1_variant=bc1Parallel59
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
adb logcat -c
# Persist diagnostics while tests run: a dead emulator must not erase the original failure.
bc1_logcat_pid=
start_logcat() {
  adb logcat -v threadtime > BC-1/app/build/reports/androidTests/logcat.txt 2>&1 &
  bc1_logcat_pid=$!
}
stop_logcat() {
  if [ -n "$bc1_logcat_pid" ]; then
    kill "$bc1_logcat_pid" 2>/dev/null || true
    wait "$bc1_logcat_pid" 2>/dev/null || true
    bc1_logcat_pid=
  fi
}
start_logcat
trap stop_logcat EXIT
# A split run uses independent clean emulators with the same signed APK. The
# verification job combines their evidence and applies the full native checks.
phase=${BC1_RUN_PHASE:-all}
case "$phase" in all|preflight|full) ;; *) echo "Unknown device phase" >&2; exit 1 ;; esac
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
if [ "$bc1_guardian_failed" != 0 ]; then
  bash .github/scripts/bc1-collect-qa.sh BC-1/app/build/reports/androidTests/guardian-focused/qa || true
  exit 1
fi
bash .github/scripts/bc1-collect-qa.sh BC-1/app/build/reports/androidTests/guardian-focused/qa
adb shell am force-stop "$BC1_TEST_PACKAGE"
adb shell pm clear --user 0 "$BC1_TEST_PACKAGE" | tee BC-1/app/build/reports/androidTests/guardian-focused/reset.txt
test "$(tr -d '\r' < BC-1/app/build/reports/androidTests/guardian-focused/reset.txt)" = Success
adb logcat -c
start_logcat
# Exercise the two release blockers before longer phone, preflight and export phases.
# Keep their disposable data and evidence separate from every qualification phase.
mkdir -p BC-1/app/build/reports/androidTests/ui-focused
bc1_ui_focus_failed=0
adb shell am instrument -w -r -e class com.blackice.bc1.MenuConsistencyTest#rulersCollapsedCurvesAndSquareKeysWorkInBothWorkspaces,com.blackice.bc1.Workspace144Test#catalogIsInPlaceRestoresMediaAndSurvivesResize "${BC1_TEST_PACKAGE}.test/androidx.test.runner.AndroidJUnitRunner" | tee BC-1/app/build/reports/androidTests/ui-focused/instrumentation.txt || bc1_ui_focus_failed=1
python3 "$bc1_record" ui-focused || bc1_ui_focus_failed=1
stop_logcat
mv BC-1/app/build/reports/androidTests/logcat.txt BC-1/app/build/reports/androidTests/ui-focused/logcat.txt
if [ "$bc1_ui_focus_failed" != 0 ]; then
  bash .github/scripts/bc1-collect-qa.sh BC-1/app/build/reports/androidTests/ui-focused/qa || true
  exit 1
fi
bash .github/scripts/bc1-collect-qa.sh BC-1/app/build/reports/androidTests/ui-focused/qa
adb shell am force-stop "$BC1_TEST_PACKAGE"
adb shell pm clear --user 0 "$BC1_TEST_PACKAGE" | tee BC-1/app/build/reports/androidTests/ui-focused/reset.txt
test "$(tr -d '\r' < BC-1/app/build/reports/androidTests/ui-focused/reset.txt)" = Success
adb logcat -c
start_logcat
# Stop before the longer preflight/export phases if the current phone input/geometry
# regression fails. Its evidence and project store cannot satisfy a later phase.
mkdir -p BC-1/app/build/reports/androidTests/phone-focused
bc1_phone_focus_failed=0
adb shell am instrument -w -r -e class com.blackice.bc1.PhoneWorkspacePolishTest "${BC1_TEST_PACKAGE}.test/androidx.test.runner.AndroidJUnitRunner" | tee BC-1/app/build/reports/androidTests/phone-focused/instrumentation.txt || bc1_phone_focus_failed=1
python3 "$bc1_record" phone-focused || bc1_phone_focus_failed=1
stop_logcat
mv BC-1/app/build/reports/androidTests/logcat.txt BC-1/app/build/reports/androidTests/phone-focused/logcat.txt
if [ "$bc1_phone_focus_failed" != 0 ]; then
  bash .github/scripts/bc1-collect-qa.sh BC-1/app/build/reports/androidTests/phone-focused/qa || true
  exit 1
fi
bash .github/scripts/bc1-collect-qa.sh BC-1/app/build/reports/androidTests/phone-focused/qa
adb shell am force-stop "$BC1_TEST_PACKAGE"
adb shell pm clear --user 0 "$BC1_TEST_PACKAGE" | tee BC-1/app/build/reports/androidTests/phone-focused/reset.txt
test "$(tr -d '\r' < BC-1/app/build/reports/androidTests/phone-focused/reset.txt)" = Success
adb logcat -c
start_logcat
# Check startup, diagnostics, input and inspector flows before the full export suite.
# Repeat the two corrected visual regressions here so they fail before the long export suite.
# This supplements, rather than replaces, the full instrumentation run below.
adb shell am instrument -w -r -e class com.blackice.bc1.MenuConsistencyTest#rulersCollapsedCurvesAndSquareKeysWorkInBothWorkspaces,com.blackice.bc1.Workspace144Test#catalogIsInPlaceRestoresMediaAndSurvivesResize,com.blackice.bc1.UiGuardianPhoneRegressionTest,com.blackice.bc1.DesktopHeaderTest,com.blackice.bc1.ControlAppearanceTest,com.blackice.bc1.AccessibilityPolishTest,com.blackice.bc1.UiContinuationTest,com.blackice.bc1.ReleaseNotesTest,com.blackice.bc1.engine.IceLiteStartupTest,com.blackice.bc1.ExportDiagnosticsUiTest,com.blackice.bc1.VideoEditorTest#missingMediaRecordsRedactedCauseAndNextExportRecovers,com.blackice.bc1.InputMappingTest,com.blackice.bc1.CatalogLayoutTest,com.blackice.bc1.DynamicWorkspaceVisualTest,com.blackice.bc1.PhoneWorkspacePolishTest,com.blackice.bc1.TemplateConsistencyTest,com.blackice.bc1.ImportMediaSelectionTest,com.blackice.bc1.DeviceFilesImportTest,com.blackice.bc1.MediaPoolImportTest,com.blackice.bc1.LayerOrderUiTest,com.blackice.bc1.EffectPreviewTest,com.blackice.bc1.PlaybackButtonTest,com.blackice.bc1.InspectorControlsTest,com.blackice.bc1.PhoneDiagnosticsUpdateTest,com.blackice.bc1.TracePressureTest,com.blackice.bc1.FootageWorkspaceTest,com.blackice.bc1.PhoneMediaSpaceTest,com.blackice.bc1.TimelineInteractionTest,com.blackice.bc1.TransformControlsTest "${BC1_TEST_PACKAGE}.test/androidx.test.runner.AndroidJUnitRunner" | tee BC-1/app/build/reports/androidTests/inspector-preflight.txt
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
adb logcat -c
start_logcat
fi
adb shell am instrument -w -r "${BC1_TEST_PACKAGE}.test/androidx.test.runner.AndroidJUnitRunner" | tee BC-1/app/build/reports/androidTests/instrumentation.txt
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
sed -n '/^There w\(as\|ere\) [0-9]* failure/,/^FAILURES!!!/p' BC-1/app/build/reports/androidTests/instrumentation.txt | head -120 || true
if rg 'FAILURES!!!|INSTRUMENTATION_FAILED|Process crashed' BC-1/app/build/reports/androidTests/instrumentation.txt; then exit 1; fi
rg '^OK \([0-9]+ tests?\)' BC-1/app/build/reports/androidTests/instrumentation.txt

# Validate the exported bytes independently of the Android media stack.
for name in acceptance-1080p-0 acceptance-1080p-1 acceptance-1080p-2 recovery-1080p recovery-media3-1080p; do
ACCEPTANCE_MP4="BC-1/app/build/reports/androidTests/qa/${name}.mp4"
ffmpeg -v error -xerror -i "$ACCEPTANCE_MP4" -f null -
ffprobe -v error -show_streams -show_format -of json "$ACCEPTANCE_MP4" > "${ACCEPTANCE_MP4}.ffprobe.json"
python3 - "${ACCEPTANCE_MP4}.ffprobe.json" <<'PYVERIFY'
import json, sys
from pathlib import Path
report=json.loads(Path(sys.argv[1]).read_text())
video=next(s for s in report['streams'] if s['codec_type']=='video')
audio=next(s for s in report['streams'] if s['codec_type']=='audio')
assert (video['codec_name'],video['width'],video['height'])==('h264',1920,1080), video
assert audio['codec_name']=='aac', audio
assert 3 < float(report['format']['duration']) < 5, report['format']
print('Independent MP4 check passed:', sys.argv[1], 'H.264 1920x1080 + AAC; decoded without errors')
PYVERIFY
done

# A/V speed changes must change both presentation duration and exported timestamps.
SPEED_MP4="BC-1/app/build/reports/androidTests/qa/speed-180p.mp4"
ffmpeg -v error -xerror -i "$SPEED_MP4" -f null -
ffprobe -v error -show_streams -show_format -of json "$SPEED_MP4" > "${SPEED_MP4}.ffprobe.json"
python3 - "${SPEED_MP4}.ffprobe.json" <<'PYVERIFY'
import json,sys
report=json.load(open(sys.argv[1]))
video=next(s for s in report['streams'] if s['codec_type']=='video')
audio=next(s for s in report['streams'] if s['codec_type']=='audio')
assert video['codec_name']=='h264' and audio['codec_name']=='aac'
assert 4.8<float(report['format']['duration'])<5.2, report['format']
assert abs(float(video['duration'])-float(audio['duration']))<.2, (video,audio)
print('Independent speed MP4 check passed: synchronized H.264/AAC, five seconds')
PYVERIFY

# ICE Lite (custom engine) export: decoded independently, frame count and A/V sync checked.
CORE_MP4="BC-1/app/build/reports/androidTests/qa/bc-core-1080p.mp4"
ffmpeg -v error -xerror -i "$CORE_MP4" -f null -
ffprobe -v error -count_frames -show_streams -show_format -of json "$CORE_MP4" > "${CORE_MP4}.ffprobe.json"
python3 - "${CORE_MP4}.ffprobe.json" <<'PYVERIFY'
import json,sys
report=json.load(open(sys.argv[1]))
video=next(s for s in report['streams'] if s['codec_type']=='video')
audio=next(s for s in report['streams'] if s['codec_type']=='audio')
assert (video['codec_name'],video['width'],video['height'])==('h264',1920,1080), video
assert audio['codec_name']=='aac' and int(audio['sample_rate'])==48000 and int(audio['channels'])==2, audio
assert 3.3<float(report['format']['duration'])<3.7, report['format']
assert int(video['nb_read_frames'])==105, video['nb_read_frames']
assert abs(float(video['duration'])-float(audio['duration']))<.15, (video['duration'],audio['duration'])
print('Independent ICE Lite MP4 check passed: H.264 1920x1080 105 frames + AAC 48 kHz stereo, synchronized')
PYVERIFY

# ICE Lite 60 fps export of a 120 fps source: exact frame count and rate, decoded independently.
FPS_MP4="BC-1/app/build/reports/androidTests/qa/bc-core-60fps.mp4"
ffmpeg -v error -xerror -i "$FPS_MP4" -f null -
ffprobe -v error -count_frames -show_streams -show_format -of json "$FPS_MP4" > "${FPS_MP4}.ffprobe.json"
python3 - "${FPS_MP4}.ffprobe.json" <<'PYVERIFY'
import json,sys
report=json.load(open(sys.argv[1]))
video=next(s for s in report['streams'] if s['codec_type']=='video')
assert video['codec_name']=='h264' and (video['width'],video['height'])==(640,360), video
assert int(video['nb_read_frames'])==120, video['nb_read_frames']
num,den=map(int,video['avg_frame_rate'].split('/'))
assert abs(num/den-60)<0.5, video['avg_frame_rate']
print('Independent ICE Lite 60 fps check passed: 120 frames at', video['avg_frame_rate'])
PYVERIFY

# ICE Lite HEVC export and multi-pass (staged) export: decoded independently.
for spec in "bc-core-hevc.mp4:hevc:105" "bc-core-staged.mp4:h264:60"; do
IFS=: read -r name codec frames <<<"$spec"
MP4="BC-1/app/build/reports/androidTests/qa/$name"
ffmpeg -v error -xerror -i "$MP4" -f null -
ffprobe -v error -count_frames -show_streams -show_format -of json "$MP4" > "$MP4.ffprobe.json"
python3 - "$MP4.ffprobe.json" "$codec" "$frames" <<'PYVERIFY'
import json,sys
report=json.load(open(sys.argv[1]))
video=next(s for s in report['streams'] if s['codec_type']=='video')
assert video['codec_name']==sys.argv[2], video['codec_name']
assert int(video['nb_read_frames'])==int(sys.argv[3]), video['nb_read_frames']
assert any(s['codec_type']=='audio' and s['codec_name']=='aac' for s in report['streams'])
print('Independent ICE Lite check passed:', sys.argv[1], sys.argv[2], sys.argv[3], 'frames + AAC')
PYVERIFY
done

# Native shape-only projects must export without a dummy source video.
SHAPES_MP4="BC-1/app/build/reports/androidTests/qa/v130-shapes-only.mp4"
ffmpeg -v error -xerror -i "$SHAPES_MP4" -f null -
ffprobe -v error -count_frames -show_streams -show_format -of json "$SHAPES_MP4" > "$SHAPES_MP4.ffprobe.json"
python3 - "$SHAPES_MP4.ffprobe.json" <<'PYVERIFY'
import json,sys
report=json.load(open(sys.argv[1]))
video=next(s for s in report['streams'] if s['codec_type']=='video')
assert video['codec_name']=='h264' and video['height']==180,video
assert int(video['nb_read_frames'])==30,video
assert .9<float(report['format']['duration'])<1.2,report['format']
print('Independent vector-only export check passed: H.264, 180p, 30 frames, one second')
PYVERIFY

# Source orientation exports must decode independently too (pixel positions checked on Android).
for rotation in 0 90 180 270; do
  ffmpeg -v error -xerror -i "BC-1/app/build/reports/androidTests/qa/orientation-${rotation}.mp4" -f null -
  echo "Independent orientation export check passed: ${rotation} degrees"
done

# Two complete revolutions in each direction, retained after save/reopen.
for turn in clockwise counterclockwise; do
  ffmpeg -v error -xerror -i "BC-1/app/build/reports/androidTests/qa/turns-${turn}.mp4" -f null -
  echo "Independent cumulative rotation decode passed: ${turn}"
done

# Animated fill and 10000% shapes through both real export backends.
for engine in ice media3; do
  ffmpeg -v error -xerror -i "BC-1/app/build/reports/androidTests/qa/v143-fill-${engine}.mp4" -f null -
  echo "Independent animated-fill export decode passed: ${engine}"
done

# v1.4.4: five actual canvas ratios and shape unions through both engines.
for file in BC-1/app/build/reports/androidTests/qa/v144-*.mp4; do
 ffmpeg -v error -xerror -i "$file" -f null -
 ffprobe -v error -show_streams -show_format -of json "$file" > "$file.ffprobe.json"
 echo "Independent canvas/shape decode passed: $file"
done

# v1.4.5: recovered Fit/Fill and exact quadratic easing through both real engines.
for engine in ice media3; do
 ffmpeg -v error -xerror -i "BC-1/app/build/reports/androidTests/qa/v145-framing-${engine}.mp4" -f null -
 echo "Independent recovered framing/easing decode passed: ${engine}"
done

# Reverse: frames run backwards (checked in the instrumentation test) and the 0.2 s tone that opens the source must
# now close the reversed file.
REVERSED_MP4="BC-1/app/build/reports/androidTests/qa/v150-reversed.mp4"
ffmpeg -v error -xerror -i "$REVERSED_MP4" -f null -
head_db=$(ffmpeg -hide_banner -ss 0 -t 0.3 -i "$REVERSED_MP4" -vn -af volumedetect -f null - 2>&1 | sed -n 's/.*max_volume: \(-\?[0-9.]*\) dB.*/\1/p' | tail -1)
tail_db=$(ffmpeg -hide_banner -ss 1.7 -t 0.3 -i "$REVERSED_MP4" -vn -af volumedetect -f null - 2>&1 | sed -n 's/.*max_volume: \(-\?[0-9.]*\) dB.*/\1/p' | tail -1)
echo "reversed audio: first 0.3 s max ${head_db} dB, last 0.3 s max ${tail_db} dB"
python3 -c "import sys; h=float('${head_db:--91}'); t=float('${tail_db:--91}'); sys.exit(0 if t > h + 20 else 1)" || { echo "Reversed audio is not reversed"; exit 1; }

for engine in ice media3; do
  bc1_stack_mp4="BC-1/app/build/reports/androidTests/qa/v154-stack-${engine}.mp4"
  ffmpeg -v error -xerror -i "$bc1_stack_mp4" -f null -
  ffprobe -v error -show_streams -show_format -of json "$bc1_stack_mp4" > "${bc1_stack_mp4}.ffprobe.json"
  python3 - "${bc1_stack_mp4}.ffprobe.json" <<'PYV154'
import json,sys
report=json.load(open(sys.argv[1]));video=next(s for s in report['streams'] if s['codec_type']=='video')
assert (video['width'],video['height'])==(180,320),video
assert 1.1<float(report['format']['duration'])<1.4,report['format']
print('Independent three-effect portrait MP4 check passed:',sys.argv[1], '180x320; decoded without errors')
PYV154
done

# Validate the complete retained catalog/workspace and new phone/import evidence.
if [ "$phase" = all ]; then python3 "$bc1_record" native; fi
python3 "$bc1_record" matrix
