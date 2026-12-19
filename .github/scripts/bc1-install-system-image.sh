#!/usr/bin/env bash
# Preinstall the exact emulator-runner image. A truncated SDK ZIP must not
# prevent the entire Android suite from running without a bounded retry.
bc1_install_system_image() {
  local attempt status=0
  for attempt in 1 2; do
    # yes can receive SIGPIPE after sdkmanager exits successfully. Preserve
    # sdkmanager/timeout's exit status even when the caller enables pipefail.
    if (set +o pipefail; yes | timeout --kill-after=10s 300s sdkmanager --install 'system-images;android-35;google_apis;x86_64' --channel=0); then
      return 0
    else
      status=$?
    fi
    if (( attempt == 1 )); then
      echo "Android system image install failed (exit $status); retrying the same SDK package." >&2
      sleep 5
    fi
  done
  return "$status"
}
if [[ ${BASH_SOURCE[0]} == "$0" ]]; then
  set -euo pipefail
  bc1_install_system_image
fi
