#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/bc1-install-system-image.sh"
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
# Keep the real timeout and yes processes, but isolate PATH so sdkmanager
# is available only under the fake SDK root, as on the Android CI runner.
mkdir -p "$work/path" "$work/sdk with spaces/cmdline-tools/latest/bin"
for tool in timeout yes find sort tail cat; do
  ln -s "$(command -v "$tool")" "$work/path/$tool"
done
export BC1_FIXTURE="$work"
export ANDROID_HOME="$work/sdk with spaces"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
cat > "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" <<'SDK'
#!/bin/bash
set -eu
expected=("--sdk_root=$ANDROID_SDK_ROOT" --install 'system-images;android-35;google_apis;x86_64' --channel=0)
[[ "$#" == "${#expected[@]}" ]] || exit 99
i=0
for arg in "$@"; do
  [[ "$arg" == "${expected[i]}" ]] || exit 99
  i=$((i+1))
done
read -r call < "$BC1_FIXTURE/calls"
printf '%s\n' "$((call+1))" > "$BC1_FIXTURE/calls"
printf '%s\n' "$0" > "$BC1_FIXTURE/executable"
mapfile -t results < "$BC1_FIXTURE/results"
exit "${results[call]:-98}"
SDK
chmod +x "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
sleep() { [[ "$*" == 5 ]] || return 99; sleeps=$((sleeps+1)); }
passed=0 failed=0
check() {
  local name=$1 want_status=$2 want_calls=$3 want_sleeps=$4 want_executable=$5 status=0 actual_executable
  shift 5
  printf '%s\n' "$@" > "$work/results"
  printf '0\n' > "$work/calls"
  : > "$work/executable"
  sleeps=0
  PATH="$work/path" bc1_install_system_image || status=$?
  actual_executable=$(cat "$work/executable")
  if [[ "$status $(cat "$work/calls") $sleeps" == "$want_status $want_calls $want_sleeps" && "$actual_executable" == "$want_executable" ]]; then
    printf 'PASS: %s\n' "$name"; passed=$((passed+1))
  else
    printf 'FAIL: %s (status=%s calls=%s sleeps=%s executable=%s)\n' "$name" "$status" "$(cat "$work/calls")" "$sleeps" "$actual_executable"; failed=$((failed+1))
  fi
}
latest="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
check first-success-without-path 0 1 0 "$latest" 0
check zip-failure-then-success 0 2 1 "$latest" 1 0
check timeout-then-success 0 2 1 "$latest" 124 0
check persistent-zip-failure 1 2 1 "$latest" 1 1
check final-timeout 124 2 1 "$latest" 1 124
mkdir -p "$ANDROID_HOME/cmdline-tools/9.0/bin" "$ANDROID_HOME/cmdline-tools/12.0/bin"
cp "$latest" "$ANDROID_HOME/cmdline-tools/9.0/bin/sdkmanager"
cp "$latest" "$ANDROID_HOME/cmdline-tools/12.0/bin/sdkmanager"
check prefer-latest 0 1 0 "$latest" 0
rm "$latest"
versioned="$ANDROID_HOME/cmdline-tools/12.0/bin/sdkmanager"
check versioned-fallback 0 1 0 "$versioned" 0
unset ANDROID_HOME
check sdk-root-fallback 0 1 0 "$versioned" 0
rm "$versioned" "$ANDROID_SDK_ROOT/cmdline-tools/9.0/bin/sdkmanager"
check missing-executable 127 0 0 '' 0
unset ANDROID_SDK_ROOT
check missing-sdk-root 127 0 0 '' 0
printf 'System image installer: %s passed, %s failed, 0 skipped\n' "$passed" "$failed"
[[ "$failed" == 0 ]]
