#!/usr/bin/env bash
set -euo pipefail
export BC1_TEST_PACKAGE=com.blackice.bc1.preview BC1_USE_PREBUILT=1
# The older version must be installed first in this fresh disposable emulator. This gate
# never uninstalls/clears it; the subsequent independent regression suite uses disposable data.
python3 .github/scripts/bc1-v1510-upgrade.py
mkdir -p BC-1/app/build/reports/androidTests
bash .github/scripts/bc1-device-checks.sh 2>&1 | tee BC-1/app/build/reports/androidTests/device-checks.log
# Matrix evidence is already produced by the full instrumentation suite; validate it without
# rerunning tests or rebuilding the application after qualification.
python3 .github/scripts/bc1-v1510-release-record.py matrix
