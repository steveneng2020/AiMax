#!/usr/bin/env python3
"""Inspect the exact refs supplied by Git's pre-push hook."""
from __future__ import annotations
import argparse
import re
import subprocess
import sys

ZERO = "0" * 40
PRODUCTION_PATH = re.compile(r"^app/src/(main|debug|release|profile)/")
TEST_PATH = re.compile(r"^(app|terminal-[a-z]+)/src/.*\.kt$")


def git(*args: str):
    return subprocess.run(["git", *args], text=True, capture_output=True)


def resolve_commit(value: str):
    result = git("rev-parse", "--verify", f"{value}^{{commit}}")
    return result.stdout.strip() if result.returncode == 0 else None


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("remote", nargs="?", default="origin")
    parser.add_argument("--paths", action="store_true")
    parser.add_argument("--quality-tips", action="store_true")
    parser.add_argument("--artifact-tips", action="store_true")
    parser.add_argument("--test-tips", action="store_true")
    args = parser.parse_args()
    rows = [line.split() for line in sys.stdin if line.strip()]
    if not rows:
        print("pre-push gave no refs; cannot verify push", file=sys.stderr)
        return 2

    paths: set[str] = set()
    all_tips: set[str] = set()
    artifact_tips: set[str] = set()
    test_tips: set[str] = set()
    for fields in rows:
        if len(fields) != 4:
            print(f"invalid pre-push row: {' '.join(fields)}", file=sys.stderr)
            return 2
        local_ref, local_sha, remote_ref, remote_sha = fields
        if local_sha == ZERO:  # deleting a branch/tag has no new content to validate
            continue
        tip = resolve_commit(local_sha)
        if tip is None:
            print(f"cannot resolve pushed ref {local_ref} to commit", file=sys.stderr)
            return 2
        if remote_sha == ZERO:
            main_ref = f"refs/remotes/{args.remote}/main"
            main_sha = resolve_commit(main_ref)
            if main_sha is None:
                print(f"missing {main_ref}; fetch remote main before pushing a new ref", file=sys.stderr)
                return 2
            base_result = git("merge-base", main_sha, tip)
            if base_result.returncode or not base_result.stdout.strip():
                print(f"cannot determine new-ref baseline for {remote_ref}", file=sys.stderr)
                return 2
            base = base_result.stdout.strip()
        else:
            base = resolve_commit(remote_sha)
            if base is None:
                print(f"remote base object missing for {remote_ref}; fetch before push", file=sys.stderr)
                return 2
            if git("merge-base", "--is-ancestor", base, tip).returncode:
                print(f"non-fast-forward ref update: {remote_ref}", file=sys.stderr)
                return 2

        diff = git("diff", "--name-only", base, tip, "--")
        if diff.returncode:
            print(diff.stderr, file=sys.stderr)
            return 2
        ref_paths = {path for path in diff.stdout.splitlines() if path}
        paths.update(ref_paths)
        # Validate every pushed non-deletion tip, including tags/new refs with an empty
        # diff against the baseline; content-based artifact/test gates remain selective.
        all_tips.add(tip)
        if any(TEST_PATH.match(path) for path in ref_paths):
            test_tips.add(tip)
        if any(
            path in {"CHANGELOG.md", "scripts/parse-changelog.py", "app/build.gradle.kts"}
            or path.startswith("scripts/")
            or path.startswith(".githooks/")
            or path.startswith(".github/workflows/")
            or PRODUCTION_PATH.match(path)
            for path in ref_paths
        ):
            artifact_tips.add(tip)

    if args.quality_tips:
        values = all_tips
    elif args.artifact_tips:
        values = artifact_tips
    elif args.test_tips:
        values = test_tips
    else:
        values = paths
    for value in sorted(values):
        print(value)
    return 0


if __name__ == "__main__":
    sys.exit(main())
