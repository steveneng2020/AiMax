#!/bin/sh
# Install the repository's versioned Git hooks in this working clone.
set -eu
ROOT=$(git rev-parse --show-toplevel)
cd "$ROOT"
for hook in pre-commit pre-push commit-msg; do
  [ -f ".githooks/$hook" ] || { echo "missing required hook: .githooks/$hook" >&2; exit 1; }
  chmod 755 ".githooks/$hook"
done
git config --local core.hooksPath .githooks
actual=$(git config --local --get core.hooksPath)
[ "$actual" = ".githooks" ] || { echo "failed to install hooks" >&2; exit 1; }
echo "Installed .githooks for this clone."
