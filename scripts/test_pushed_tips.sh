#!/usr/bin/env bash
# Run Android unit tests from every exact commit tip whose pushed range changes Kotlin.
set -euo pipefail
ROOT=$(git rev-parse --show-toplevel)
cd "$ROOT"
ANDROID_HOME=${ANDROID_HOME:-/opt/android-sdk}
export ANDROID_HOME ANDROID_SDK_ROOT=${ANDROID_SDK_ROOT:-$ANDROID_HOME}
if [[ $# -eq 0 ]]; then
  echo "usage: $0 <commit> [<commit> ...]" >&2
  exit 2
fi
TMP=$(mktemp -d "${TMPDIR:-/tmp}/aimax-push-tests.XXXXXX")
cleanup() {
  for path in "$TMP"/*; do
    [[ -d "$path" ]] || continue
    git -C "$ROOT" worktree remove --force "$path" >/dev/null 2>&1 || true
  done
  rm -rf "$TMP"
}
trap cleanup EXIT INT TERM
index=0
for tip in "$@"; do
  if ! git cat-file -e "$tip^{commit}" 2>/dev/null; then
    echo "[FAIL] pushed test tip is not a commit: $tip" >&2
    exit 1
  fi
  index=$((index + 1))
  checkout="$TMP/tip-$index"
  echo "== Android unit tests for exact pushed commit $tip =="
  git worktree add --detach --quiet "$checkout" "$tip"
  if ! (cd "$checkout" && sh gradlew :app:testUniversalDebugUnitTest --offline) >"$TMP/test-$index.log" 2>&1; then
    cat "$TMP/test-$index.log"
    echo "[FAIL] Android unit tests failed for $tip" >&2
    exit 1
  fi
  tail -n 18 "$TMP/test-$index.log"
  echo "[PASS] Android unit tests passed for exact pushed commit $tip"
done
