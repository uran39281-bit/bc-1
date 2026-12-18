#!/usr/bin/env bash
# Bounded retry of an authenticated package-index refresh. Do not install
# packages from a partial or failed update; never change trust settings.
bc1_apt_update() {
  local attempt status=0
  for attempt in 1 2; do
    if sudo timeout --kill-after=10s 480s apt-get "$@" -o Acquire::Languages=none -o APT::Update::Error-Mode=any update; then
      return 0
    else
      status=$?
    fi
    if (( attempt == 1 )); then
      echo "APT index refresh failed (exit $status); retrying the same authenticated sources." >&2
      sleep 5
    fi
  done
  return "$status"
}
