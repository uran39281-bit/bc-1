#!/usr/bin/env bash
set -euo pipefail
collector=$(realpath "${1:-$(dirname "$0")/bc1-collect-qa.sh}")
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
mkdir "$work/bin"
cat > "$work/bin/adb" <<'MOCK'
#!/usr/bin/env bash
set -euo pipefail
case "$1" in
  root) [ "$MODE" != root_disconnect ] ;;
  wait-for-device) : ;;
  shell) if [ "$MODE" = no_root ]; then echo 2000; else printf '0\r\n'; fi ;;
  pull)
    count=$(cat "$COUNT" 2>/dev/null || echo 0)
    count=$((count+1)); echo "$count" > "$COUNT"
    dest=$3
    case "$MODE" in
      persistent) printf partial > "$dest/partial.png"; exit 1 ;;
      retry) if [ "$count" = 1 ]; then printf partial > "$dest/partial.png"; exit 1; fi ;;
      empty) exit 0 ;;
    esac
    mkdir -p "$dest/nested"
    printf complete > "$dest/phone.png"
    printf complete > "$dest/nested/receipt.json"
    ;;
  *) exit 99 ;;
esac
MOCK
# Keep retries deterministic and fast in this host-only test.
printf '#!/bin/sh\nexit 0\n' > "$work/bin/sleep"
chmod +x "$work/bin/adb" "$work/bin/sleep"
export PATH="$work/bin:$PATH"
export COUNT="$work/count"
for MODE in clean root_disconnect retry persistent empty no_root occupied; do
  export MODE
  rm -f "$COUNT"
  dest="$work/$MODE"
  mkdir "$dest"
  if [ "$MODE" = occupied ]; then printf old > "$dest/old.png"; fi
  status=0
  bash "$collector" "$dest" > "$work/$MODE.log" 2>&1 || status=$?
  case "$MODE" in
    clean|root_disconnect|retry)
      test "$status" = 0
      test "$(cat "$dest/phone.png")" = complete
      test "$(cat "$dest/nested/receipt.json")" = complete
      test ! -e "$dest/partial.png"
      expected=1; [ "$MODE" != retry ] || expected=2
      test "$(cat "$COUNT")" = "$expected"
      ;;
    occupied)
      test "$status" != 0
      test "$(cat "$dest/old.png")" = old
      test ! -e "$COUNT"
      ;;
    *)
      test "$status" != 0
      test -z "$(find "$dest" -mindepth 1 -print -quit)"
      if [ "$MODE" = no_root ]; then test ! -e "$COUNT"; else test "$(cat "$COUNT")" = 3; fi
      ;;
  esac
  test -z "$(find "$work" -maxdepth 1 -name "$MODE.pull.*" -print -quit)"
  echo "PASS: $MODE"
done
