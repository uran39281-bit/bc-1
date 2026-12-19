#!/usr/bin/env bash
# Publish one immutable QA snapshot with bounded retries; never force or reparent.
set -euo pipefail
remote=$1 target=$2 message=$3
export GIT_TERMINAL_PROMPT=0
git check-ref-format "$target"
[[ "$target" == refs/heads/qa-screenshots/* ]] || exit 2
delay=${BC1_QA_RETRY_DELAY:-2}
retry() {
  local n rc
  for n in 1 2 3; do
    if timeout 90s git "$@"; then return 0; else rc=$?; fi
    if (( n < 3 )); then sleep "$delay"; fi
  done
  return "$rc"
}
lookup() {
  local n rc result sha ref
  for n in 1 2 3; do
    if result=$(timeout 90s git ls-remote --exit-code "$remote" "$target"); then
      read -r sha ref <<< "$result"
      [[ "$ref" == "$target" && "$sha" =~ ^[0-9a-f]{40}$ ]] || return 1
      printf '%s\n' "$sha"
      return 0
    else
      rc=$?
      # Exit 2 means no matching ref, not a network failure.
      if (( rc == 2 )); then return 0; fi
    fi
    if (( n < 3 )); then sleep "$delay"; fi
  done
  return "$rc"
}
base=$(lookup)
tree=$(git write-tree)
parents=()
if [[ -n "$base" ]]; then
  retry fetch -q "$remote" "$target"
  [[ $(git rev-parse FETCH_HEAD) == "$base" ]] || { echo 'QA ref changed during fetch' >&2; exit 1; }
  parents=(-p "$base")
fi
commit=$(git -c user.name=bc1-ci -c user.email=bc1-ci@users.noreply.github.com commit-tree "$tree" "${parents[@]}" -m "$message")
for n in 1 2 3; do
  if timeout 90s git push -q "$remote" "$commit:$target"; then exit 0; fi
  # A lost response can mean the server already accepted the commit. Never
  # generate a different commit or overwrite a concurrent publisher.
  if current=$(lookup); then
    if [[ "$current" == "$commit" ]]; then exit 0; fi
    if [[ "$current" != "$base" ]]; then
      echo 'QA ref changed concurrently; refusing to overwrite' >&2
      exit 1
    fi
  fi
  if (( n < 3 )); then sleep "$delay"; fi
done
echo 'QA publication failed after bounded retries' >&2
exit 1
