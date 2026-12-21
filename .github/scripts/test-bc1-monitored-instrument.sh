#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/.github/scripts" "$work/bin"
cp "$here/bc1-monitored-instrument.sh" "$here/bc1-recover-launcher.sh" "$work/.github/scripts/"
cat > "$work/bin/adb" <<'MOCK'
#!/usr/bin/env bash
set -eu
# Wait for actual mock state transitions, not for a guessed scheduler interval.
wait_for() {
  local i
  for ((i=0; i<500; i++)); do
    [[ -e "$1" ]] && return 0
    /bin/sleep .02
  done
  echo "Timed out waiting for mock event $1" >&2
  touch "$TIMED_OUT"
  return 1
}
set_state() {
  printf '%s\n' "$1" > "$STATE.tmp"
  mv "$STATE.tmp" "$STATE"
}
case "$*" in
  'get-serialno') echo "$SERIAL";;
  'shell dumpsys window')
    state=$(cat "$STATE")
    printf '%s\n' "$state"
    if [[ $state == *'Application Not Responding:'* || $MODE == healthy ]]; then touch "$OBSERVED"; else touch "$INITIAL"; fi;;
  'shell am force-stop --user 0 com.google.android.apps.nexuslauncher')
    echo stop >> "$CALLS"
    set_state 'mCurrentFocus=Window{abc u0 com.blackice.bc1.preview59/.EditorActivity}'
    touch "$RECOVERED";;
  'shell am instrument -w -r -e class exact.Suite exact.Runner')
    echo instrument >> "$CALLS"
    if [[ $GITHUB_ACTIONS == true && $SERIAL =~ ^emulator-[0-9]+$ && $MODE != healthy ]]; then wait_for "$INITIAL"; fi
    case "$MODE" in
      launcher|failure|physical) set_state 'mCurrentFocus=Window{abc u0 Application Not Responding: com.google.android.apps.nexuslauncher}';;
      app) set_state 'mCurrentFocus=Window{abc u0 Application Not Responding: com.blackice.bc1.preview59}';;
    esac
    if [[ $GITHUB_ACTIONS == true && $SERIAL =~ ^emulator-[0-9]+$ ]]; then
      wait_for "$OBSERVED"
      case "$MODE" in launcher|failure) wait_for "$RECOVERED";; esac
    fi
    if [[ $MODE == failure || ( $MODE == launcher && $(cat "$STATE") == *'Not Responding'* ) ]]; then exit 1; fi
    echo 'OK (1 test)' ;;
  *) exit 3;;
esac
MOCK
printf '#!/bin/bash\nexec /bin/sleep "${MOCK_POLL_DELAY:-.02}"\n' > "$work/bin/sleep"
chmod +x "$work/bin/"*
export PATH="$work/bin:$PATH" GITHUB_ACTIONS=true STATE="$work/state" CALLS="$work/calls" INITIAL="$work/initial" OBSERVED="$work/observed" RECOVERED="$work/recovered" TIMED_OUT="$work/timed-out"
cd "$work"
failed=0
run() {
  export MODE=$1 SERIAL=$2 GITHUB_ACTIONS=$3
  : > "$CALLS"
  rm -f "$INITIAL" "$OBSERVED" "$RECOVERED" "$TIMED_OUT"
  echo 'mCurrentFocus=Window{abc u0 com.blackice.bc1.preview59/.EditorActivity}' > "$STATE"
  local rc=0 stops instruments observed=0 expected_observed=0
  bash .github/scripts/bc1-monitored-instrument.sh "logs/$MODE" -w -r -e class exact.Suite exact.Runner > "$work/run.log" 2>&1 || rc=$?
  stops=$(grep -c '^stop$' "$CALLS" || true)
  instruments=$(grep -c '^instrument$' "$CALLS" || true)
  [[ ! -e "$OBSERVED" ]] || observed=1
  if [[ $GITHUB_ACTIONS == true && $SERIAL =~ ^emulator-[0-9]+$ ]]; then expected_observed=1; fi
  if [[ $rc == "$4" && $stops == "$5" && $instruments == 1 && $observed == "$expected_observed" && ! -e "$TIMED_OUT" ]]; then
    echo "PASS $1 poll=${MOCK_POLL_DELAY:-.02}"
  else
    echo "FAIL $1 rc=$rc stops=$stops instruments=$instruments observed=$observed expected=$expected_observed"
    cat "$work/run.log" >&2
    failed=$((failed+1))
  fi
}
for MOCK_POLL_DELAY in .02 .75; do
  export MOCK_POLL_DELAY
  run launcher emulator-5554 true 0 1
  run failure emulator-5554 true 1 1
  run app emulator-5554 true 1 0
  run healthy emulator-5554 true 0 0
  run physical physical-phone true 0 0
  run physical emulator-5554 false 0 0
done
exit "$((failed != 0))"
