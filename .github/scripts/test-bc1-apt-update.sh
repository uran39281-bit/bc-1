#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/bc1-apt-update.sh"

# Stub only network execution and sleep. Check the exact command on every attempt.
sudo() {
  calls=$((calls+1))
  local expected=(timeout --kill-after=10s 480s apt-get -o Dir::Etc::sourcelist=/fixture/ubuntu.sources -o Acquire::Languages=none -o APT::Update::Error-Mode=any update)
  [[ "$#" == "${#expected[@]}" ]] || exit 99
  local arg i=0
  for arg in "$@"; do
    [[ "$arg" == "${expected[i]}" ]] || exit 99
    i=$((i+1))
  done
  return "${results[calls-1]}"
}
sleep() { [[ "$*" == 5 ]] || exit 99; sleeps=$((sleeps+1)); }
check() {
  local want_status=$1 want_calls=$2 want_sleeps=$3 status=0
  shift 3
  results=("$@")
  calls=0 sleeps=0
  bc1_apt_update -o Dir::Etc::sourcelist=/fixture/ubuntu.sources || status=$?
  [[ "$status $calls $sleeps" == "$want_status $want_calls $want_sleeps" ]]
}
check 0 1 0 0
check 0 2 1 124 0
check 0 2 1 100 0
check 124 2 1 124 124
check 100 2 1 124 100
printf '%s\n' 'PASS: five APT update retry/command cases (mocked network)'
