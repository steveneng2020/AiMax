#!/bin/sh
# Compatibility shim: all gate checks are implemented in run_quality_gate.py.
set -eu
MAIN="${AIMAX_MAIN:-/root/.aimax-build}"
cd "$MAIN"
run_tests=1
run_compile=1
for arg in "$@"; do
  case "$arg" in
    --fast) run_tests=0 ;;
    --wait|--wait=*) : ;;
    *) echo "unknown gate option: $arg" >&2; exit 2 ;;
  esac
done
set --
[ "$run_compile" = 0 ] || set -- "$@" --compile
[ "$run_tests" = 0 ] || set -- "$@" --tests
exec python3 "$MAIN/scripts/run_quality_gate.py" "$@"
