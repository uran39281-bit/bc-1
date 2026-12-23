#!/usr/bin/env bash
# Preinstall the exact emulator-runner image. A truncated SDK ZIP must not
# prevent the entire Android suite from running without a bounded retry.
bc1_install_system_image() {
  local attempt status=0 sdk_root sdkmanager
  # The emulator action adds cmdline-tools to PATH only when it starts.
  # This preinstall step must resolve the executable from the SDK itself.
  sdk_root=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
  if [[ -z "$sdk_root" ]]; then
    echo 'ANDROID_HOME or ANDROID_SDK_ROOT is required for system image installation.' >&2
    return 127
  fi
  sdkmanager="$sdk_root/cmdline-tools/latest/bin/sdkmanager"
  if [[ ! -x "$sdkmanager" ]]; then
    sdkmanager=$(find "$sdk_root/cmdline-tools" -type f -executable -name sdkmanager 2>/dev/null | sort -V | tail -n 1) || sdkmanager=
  fi
  if [[ ! -f "$sdkmanager" || ! -x "$sdkmanager" ]]; then
    echo 'No executable sdkmanager found in the configured Android SDK.' >&2
    return 127
  fi
  for attempt in 1 2; do
    # yes can receive SIGPIPE after sdkmanager exits successfully. Preserve
    # sdkmanager/timeout's exit status even when the caller enables pipefail.
    if (set +o pipefail; yes | timeout --kill-after=10s 300s "$sdkmanager" --sdk_root="$sdk_root" --install 'system-images;android-35;google_apis;x86_64' --channel=0); then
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
