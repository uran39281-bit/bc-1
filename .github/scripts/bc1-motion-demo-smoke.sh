#!/usr/bin/env bash
# Exercise the exact separately installable APK produced by the build job.
set -euo pipefail

demo_package=com.blackice.bc1.motiondemo.simple
demo_results=motion-demo-results
mkdir -p "$demo_results"

collect_results() {
  demo_status=$?
  trap - EXIT
  adb logcat -d -v threadtime > "$demo_results/logcat.txt" 2>&1 || true
  adb exec-out screencap -p > "$demo_results/final-screen.png" 2>/dev/null || true
  if adb exec-out run-as "$demo_package" tar -C files -cf - qa > "$demo_results/qa.tar" 2> "$demo_results/qa-transfer.log"; then
    tar -xf "$demo_results/qa.tar" -C "$demo_results"
  fi
  rm -f "$demo_results/qa.tar"
  exit "$demo_status"
}
trap collect_results EXIT

adb wait-for-device
adb logcat -c
adb install -r -g motion-demo-artifacts/BLACK-ICE-Simple-Demo.apk
adb install -r -g motion-demo-artifacts/BLACK-ICE-Simple-Demo-Tests.apk
adb shell pm path "$demo_package" > "$demo_results/installed-package.txt"
adb shell dumpsys package "$demo_package" > "$demo_results/package.txt"
adb shell am instrument -w -r \
  -e class com.blackice.bc1.MotionDemoSmokeTest,com.blackice.bc1.editor.MotionPathRenderTest \
  "$demo_package.test/androidx.test.runner.AndroidJUnitRunner" \
  | tee "$demo_results/instrumentation.txt"

python3 - <<'PY'
import json
from pathlib import Path
import re

folder = Path('motion-demo-results')
text = (folder / 'instrumentation.txt').read_text()
finished = re.search(r'OK \((\d+) tests?\)', text)
errors = ('FAILURES!!!', 'INSTRUMENTATION_FAILED', 'Process crashed', 'INSTRUMENTATION_ABORTED')
if not finished or int(finished.group(1)) < 9 or any(error in text for error in errors):
    raise SystemExit('Native Motion Demo smoke tests did not finish successfully')
result = {'tests': int(finished.group(1)), 'failures': 0, 'package': 'com.blackice.bc1.motiondemo.simple', 'device': 'Android 35 x86_64 emulator'}
(folder / 'qualification.json').write_text(json.dumps(result, indent=2) + '\n')
print(json.dumps(result))
PY

