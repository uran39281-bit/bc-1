#!/usr/bin/env bash
set -euo pipefail
# Disposable emulator only. adbd may close the requesting connection while restarting as root.
# Verify the resulting UID rather than treating that expected disconnect as lost QA evidence.
bc1_qa_destination=${1:?Pass the QA output directory}
bc1_qa_destination=${bc1_qa_destination%/}
mkdir -p "$bc1_qa_destination"
if [ -n "$(find "$bc1_qa_destination" -mindepth 1 -print -quit)" ]; then
  echo 'Refusing to mix new QA evidence with an existing report.' >&2
  exit 1
fi
bc1_qa_package=${BC1_TEST_PACKAGE:-com.blackice.bc1.preview}
bc1_qa_stage=$(mktemp -d "${bc1_qa_destination}.pull.XXXXXX")
trap 'rm -rf -- "$bc1_qa_stage"' EXIT
# A failed adb pull can leave apparently valid screenshots behind. Retry the entire
# transfer in a clean staging directory, never publishing a partial attempt.
for bc1_attempt in 1 2 3; do
  timeout 20s adb root || true
  if timeout 30s adb wait-for-device &&
     [ "$(timeout 15s adb shell id -u | tr -d '\r')" = 0 ]; then
    rm -rf -- "$bc1_qa_stage/qa"
    mkdir "$bc1_qa_stage/qa"
    if timeout 120s adb pull "/data/user/0/$bc1_qa_package/files/qa/." "$bc1_qa_stage/qa/" &&
       [ -n "$(find "$bc1_qa_stage/qa" -type f -print -quit)" ]; then
      # rmdir also fails if another writer populated the destination meanwhile.
      rmdir -- "$bc1_qa_destination"
      mv -T -- "$bc1_qa_stage/qa" "$bc1_qa_destination"
      exit 0
    fi
  fi
  echo "QA collection attempt $bc1_attempt failed; no partial evidence published." >&2
  if [ "$bc1_attempt" != 3 ]; then sleep 2; fi
done
echo 'Cannot collect complete emulator QA files after three attempts.' >&2
exit 1
