#!/usr/bin/env python3
"""Require an archived APK built from the exact pushed commit and its changelog snapshot."""
from __future__ import annotations

import argparse
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
AAPT2 = Path("/opt/android-sdk/build-tools/35.0.0/aapt2")


def run(*args: str):
    return subprocess.run(["git", *args], cwd=ROOT, text=True, capture_output=True)


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--tree", required=True)
    parser.add_argument("--archive", required=True)
    args = parser.parse_args()

    if not AAPT2.is_file():
        print(f"[FAIL] aapt2 missing: {AAPT2}")
        return 1
    object_type = run("cat-file", "-t", args.tree)
    if object_type.returncode:
        print(f"[FAIL] candidate tree/commit does not resolve: {args.tree}")
        return 1
    if object_type.stdout.strip() == "commit":
        version_count = run("rev-list", "--count", args.tree)
        if version_count.returncode or not version_count.stdout.strip().isdigit():
            print(f"[FAIL] cannot derive versionCode for candidate commit {args.tree}")
            return 1
        expected_code = version_count.stdout.strip()
    else:
        # Worktree snapshots are Git tree objects, not commits. versionCode is derived
        # from commit history; for a local snapshot use HEAD's history count, while the
        # embedded changelog is independently checked against the exact supplied tree.
        head_count = run("rev-list", "--count", "HEAD")
        if head_count.returncode or not head_count.stdout.strip().isdigit():
            print(f"[FAIL] cannot derive versionCode baseline for candidate tree {args.tree}")
            return 1
        expected_code = head_count.stdout.strip()
    archive = Path(args.archive)
    if not archive.is_dir():
        print(f"[FAIL] APK archive directory missing: {archive}")
        return 1

    candidates = []
    for apk in archive.glob("*.apk"):
        result = subprocess.run([str(AAPT2), "dump", "badging", str(apk)], text=True, capture_output=True)
        first = result.stdout.splitlines()[0] if result.stdout else ""
        code = re.search(r"versionCode='(\d+)'", first)
        package = re.search(r"package: name='([^']+)'", first)
        if result.returncode == 0 and code and code.group(1) == expected_code and package and package.group(1).startswith("com.aimax"):
            candidates.append(apk)

    if not candidates:
        print(f"[FAIL] no archived AiMax APK matches pushed commit versionCode={expected_code}")
        return 1

    errors = []
    for apk in candidates:
        result = subprocess.run([sys.executable, "scripts/check_apk_changelog.py", str(apk), "--tree", args.tree], cwd=ROOT, text=True, capture_output=True)
        if result.returncode == 0:
            print(f"[PASS] {apk.name} matches pushed commit {args.tree} and its embedded changelog")
            return 0
        errors.append(f"{apk.name}: {result.stdout}{result.stderr}")
    print("[FAIL] matching-version APK(s) contain a different changelog:")
    for error in errors:
        print(error)
    return 1


if __name__ == "__main__":
    sys.exit(main())
