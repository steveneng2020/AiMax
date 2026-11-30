#!/usr/bin/env python3
"""Fail closed on committed secret-like strings or sensitive credential files in a candidate tree."""
from __future__ import annotations
import argparse
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PATTERN = re.compile(r"(ghp_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}|ghu_[A-Za-z0-9]{20,}|AKIA[0-9A-Z]{16}|sk-[A-Za-z0-9]{32,}|-----BEGIN (RSA |EC |DSA )?PRIVATE KEY-----)")
FORBIDDEN_FILE = re.compile(r"(?:^|/)(?:local\.properties|keystore\.properties|\.env|id_rsa|id_ed25519|[^/]+\.(?:jks|keystore))$")


def git(*args):
    return subprocess.run(["git", *args], cwd=ROOT, text=True, capture_output=True)


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--tree", default="HEAD")
    args = parser.parse_args()
    listing = git("ls-tree", "-r", "--name-only", args.tree)
    if listing.returncode:
        print(f"[FAIL] cannot inspect candidate tree {args.tree}: {listing.stderr.strip()}")
        return 1
    paths = listing.stdout.splitlines()
    bad_files = [p for p in paths if FORBIDDEN_FILE.search(p) and not p.endswith(".env.example")]
    text_paths = [p for p in paths if not p.lower().endswith((".md", ".png", ".jpg", ".webp", ".apk", ".jar", ".gz", ".zip")) and p != "scripts/check_secrets.py"]
    result = git("grep", "-n", "-I", "-E", PATTERN.pattern, args.tree, "--", *text_paths)
    hits = result.stdout.splitlines() if result.returncode == 0 else []
    if result.returncode not in (0, 1):
        print(f"[FAIL] git grep could not inspect candidate tree: {result.stderr.strip()}")
        return 1
    if bad_files or hits:
        print("[FAIL] secret scan found credential material:")
        for path in bad_files: print(f"  sensitive file: {path}")
        for hit in hits[:20]: print(f"  {hit}")
        return 1
    print(f"[PASS] candidate tree {args.tree[:12]} has no tracked credential file or secret pattern")
    return 0


if __name__ == "__main__":
    sys.exit(main())
