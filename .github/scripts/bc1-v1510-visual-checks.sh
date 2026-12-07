#!/usr/bin/env bash
set -euo pipefail

# Run against the already installed APK and matching test APK. The caller owns exact-byte
# verification/signing; this script never rebuilds or swaps the app under qualification.
bc1_visual_package=${BC1_TEST_PACKAGE:-com.blackice.bc1.preview}
bc1_visual_output=${BC1_VISUAL_REPORT_DIR:-BC-1/app/build/reports/androidTests/v1510-visual}
mkdir -p "$bc1_visual_output"
adb shell am instrument -w -r \
  -e class com.blackice.bc1.CatalogLayoutTest,com.blackice.bc1.DynamicWorkspaceVisualTest,com.blackice.bc1.UiGuardianUiTest \
  "${bc1_visual_package}.test/androidx.test.runner.AndroidJUnitRunner" \
  | tee "$bc1_visual_output/instrumentation.txt"
if rg 'FAILURES!!!|INSTRUMENTATION_FAILED|Process crashed' "$bc1_visual_output/instrumentation.txt"; then
  BC1_TEST_PACKAGE="$bc1_visual_package" bash .github/scripts/bc1-collect-qa.sh "$bc1_visual_output/qa" || true
  exit 1
fi
rg '^OK \([0-9]+ tests?\)' "$bc1_visual_output/instrumentation.txt"
BC1_TEST_PACKAGE="$bc1_visual_package" bash .github/scripts/bc1-collect-qa.sh "$bc1_visual_output/qa"
test -s "$bc1_visual_output/qa/v1510-workspace-desktop-geometry.json"
test -s "$bc1_visual_output/qa/v1510-workspace-matrix-geometry.json"
python3 - "$bc1_visual_output/qa" <<'PY'
import json, pathlib, sys
groups = {
    'matrix': {'phone-portrait', 'phone-landscape', 'tablet-large-font', 'desktop-large-font',
               'compact-desktop', 'desktop-large-font-custom', 'desktop-live-window-resize'},
    'desktop': {'desktop-default', 'desktop-resized', 'desktop-restored', 'desktop-reset'},
}
for group, required in groups.items():
    report = json.loads((pathlib.Path(sys.argv[1]) / f'v1510-workspace-{group}-geometry.json').read_text())
    observations = report['observations']
    observed = {item['name'] for item in observations}
    assert required <= observed, f'Missing visual configurations: {required - observed}'
    assert all(item['guardian_issues'] == 0 for item in observations), observations
    assert report['physical_device_tested'] is False
print('Native workspace geometry and screenshot matrix passed; emulator evidence only.')
PY
