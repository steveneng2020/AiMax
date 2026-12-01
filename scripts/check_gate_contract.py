#!/usr/bin/env python3
"""Verify the candidate tree actually contains the mandatory, wired gate set."""
from __future__ import annotations
import argparse
import os
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
REQUIRED = [
    ".githooks/pre-commit", ".githooks/pre-push", ".githooks/commit-msg",
    "scripts/check_changelog_claims.py", "scripts/check_changelog_date.py", "scripts/check_secrets.py",
    "scripts/check_changelog_ready.py", "scripts/check_release_metadata.py",
    "scripts/check_duplicate_mechanism.py", "scripts/check_pushed_apk.py",
    "scripts/push_ref_paths.py", "scripts/snapshot_tree.py", "scripts/parse-changelog.py",
    "scripts/run_quality_gate.py", "scripts/install-hooks.sh", "scripts/test_pushed_tips.sh",
    "scripts/select_previous_release_tag.py", "scripts/check_workflows.py", "scripts/requirements-gate.txt", "scripts/tests/test_quality_gates.py",
    ".github/workflows/quality-gate.yml", ".github/workflows/android-release.yml",
    "scripts/aimax-gate.sh",
]


def git(*args):
    return subprocess.run(["git", *args], cwd=ROOT, text=True, capture_output=True)


def read_tree(tree: str, path: str) -> str:
    result = git("show", f"{tree}:{path}")
    return result.stdout if result.returncode == 0 else ""


def read_tree_bytes(tree: str, path: str) -> bytes | None:
    result = subprocess.run(["git", "show", f"{tree}:{path}"], cwd=ROOT, capture_output=True)
    return result.stdout if result.returncode == 0 else None


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--ci", action="store_true")
    parser.add_argument("--tree")
    parser.add_argument("--require-local-hooks", action="store_true")
    args = parser.parse_args()
    candidate = args.tree or "HEAD"
    failures = []

    for path in REQUIRED:
        staged = read_tree_bytes(candidate, path)
        if staged is None:
            failures.append(f"required gate file missing from {candidate}: {path}")
        elif (ROOT / path).is_file() and (ROOT / path).read_bytes() != staged:
            failures.append(f"worktree checker differs from candidate tree; stage/review before commit: {path}")
    for name in ("pre-commit", "pre-push", "commit-msg"):
        entry = git("ls-tree", candidate, f".githooks/{name}").stdout.split()
        if not entry or entry[0] != "100755":
            failures.append(f"candidate hook mode must be 100755: .githooks/{name}")
        path = ROOT / ".githooks" / name
        if (not args.tree or args.require_local_hooks) and path.exists() and not os.access(path, os.X_OK):
            failures.append(f"worktree hook lacks execute bit: .githooks/{name}")

    legacy_gate = read_tree(candidate, "scripts/aimax-gate.sh")
    if "run_quality_gate.py" not in legacy_gate:
        failures.append("legacy aimax-gate wrapper does not route to unified run_quality_gate.py")

    if not args.ci or args.require_local_hooks:
        hook_path = git("config", "--get", "core.hooksPath")
        if hook_path.returncode or hook_path.stdout.strip() != ".githooks":
            failures.append("core.hooksPath is not .githooks; run scripts/install-hooks.sh")

    precommit = read_tree(candidate, ".githooks/pre-commit")
    if "run_quality_gate.py" not in precommit or "snapshot_tree.py" not in precommit:
        failures.append("pre-commit does not invoke the unified gate on a source snapshot")
    prepush = read_tree(candidate, ".githooks/pre-push")
    for token in ("push_ref_paths.py", "run_quality_gate.py", "check_pushed_apk.py", "--test-tips", "test_pushed_tips.sh"):
        if token not in prepush:
            failures.append(f"pre-push misses actual-ref check: {token}")

    release = read_tree(candidate, ".github/workflows/android-release.yml")
    for token in ("run_quality_gate.py", "--date-for", "select_previous_release_tag.py"):
        if token not in release:
            failures.append(f"android-release workflow missing mandatory check: {token}")
    if "replace_existing" in release:
        for token in (
            "replace_existing:",
            'if [[ -n "$refs" && "$replace" != "true" ]]',
            'if [[ -z "$refs" && "$replace" == "true" ]]',
            "Remove existing release and tag for explicit replacement",
            'releases/tags/$RELEASE_TAG',
            'git/refs/tags/$encoded_tag',
            "if: ${{ inputs.replace_existing }}",
            "overwrite_files: false",
        ):
            if token not in release:
                failures.append(f"explicit same-tag replacement misses safety check: {token}")
    if "date -u +%Y%m%d" in release:
        failures.append("android-release derives asset dates from runner UTC")
    import re
    if re.search(r"(?m)^  push:\s*\n    tags:", release):
        failures.append("android-release has duplicate tag-push and dispatch triggers")

    runner = read_tree(candidate, "scripts/run_quality_gate.py")
    if "check_secrets.py" not in runner or "check_workflows.py" not in runner or "--ci" not in runner:
        failures.append("unified quality runner omits mandatory checks or explicit CI mode")
    quality = read_tree(candidate, ".github/workflows/quality-gate.yml")
    for token in ("push:", "pull_request:", "run_quality_gate.py", "scripts/tests", "requirements-gate.txt"):
        if token not in quality:
            failures.append(f"quality-gate workflow missing trigger/check: {token}")
    if "paths-ignore:" in quality:
        failures.append("quality-gate excludes docs-only changes")

    if failures:
        print("[FAIL] gate contract:")
        for failure in failures:
            print(f"  - {failure}")
        return 1
    print(f"[PASS] {candidate} includes mandatory hooks/checkers and CI wiring")
    return 0


if __name__ == "__main__":
    sys.exit(main())
