#!/usr/bin/env bash
set -euo pipefail

# Run against the already installed APK and matching test APK. The caller owns exact-byte
# verification/signing; this script never rebuilds or swaps the app under qualification.
bc1_visual_package=${BC1_TEST_PACKAGE:-com.blackice.bc1.preview}
bc1_visual_output=${BC1_VISUAL_REPORT_DIR:-BC-1/app/build/reports/androidTests/v1513-visual}
mkdir -p "$bc1_visual_output"
adb shell am instrument -w -r \
  -e class com.blackice.bc1.CatalogLayoutTest,com.blackice.bc1.DynamicWorkspaceVisualTest,com.blackice.bc1.PhoneWorkspacePolishTest,com.blackice.bc1.TemplateConsistencyTest,com.blackice.bc1.ImportMediaSelectionTest,com.blackice.bc1.DeviceFilesImportTest,com.blackice.bc1.ReleaseNotesTest,com.blackice.bc1.UiGuardianUiTest,com.blackice.bc1.UiGuardianPhoneRegressionTest,com.blackice.bc1.DesktopHeaderTest,com.blackice.bc1.ControlAppearanceTest,com.blackice.bc1.AccessibilityPolishTest \
  "${bc1_visual_package}.test/androidx.test.runner.AndroidJUnitRunner" \
  | tee "$bc1_visual_output/instrumentation.txt"
if rg 'FAILURES!!!|INSTRUMENTATION_FAILED|Process crashed' "$bc1_visual_output/instrumentation.txt"; then
  BC1_TEST_PACKAGE="$bc1_visual_package" bash .github/scripts/bc1-collect-qa.sh "$bc1_visual_output/qa" || true
  exit 1
fi
rg '^OK \([0-9]+ tests?\)' "$bc1_visual_output/instrumentation.txt"
BC1_TEST_PACKAGE="$bc1_visual_package" bash .github/scripts/bc1-collect-qa.sh "$bc1_visual_output/qa"
python3 - "$bc1_visual_output" <<'PYVERIFY'
import importlib.util
from pathlib import Path
import sys
spec = importlib.util.spec_from_file_location('release_checks', '.github/scripts/bc1-v1513-release-record.py')
checks = importlib.util.module_from_spec(spec)
spec.loader.exec_module(checks)
output = Path(sys.argv[1])
checks.passed(output / 'instrumentation.txt', 1)
checks.matrix(output / 'qa')
print('Native visual qualification subset passed; full regression and signed upgrade remain required.')
PYVERIFY
