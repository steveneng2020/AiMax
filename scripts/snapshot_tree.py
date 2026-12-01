#!/usr/bin/env python3
"""Snapshot either the exact commit index or the full working tree in an isolated index."""
from __future__ import annotations
import argparse
import os
import subprocess
import sys
import tempfile
from pathlib import Path
ROOT = Path(__file__).resolve().parent.parent


def git(env, *args):
    return subprocess.run(["git", *args], cwd=ROOT, env=env, text=True, capture_output=True)


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--index", action="store_true", help="write and return the real index tree")
    args = parser.parse_args()
    if args.index:
        result = git(os.environ.copy(), "write-tree")
        if result.returncode:
            print(result.stderr, file=sys.stderr)
            return result.returncode
        print(result.stdout.strip())
        return 0

    fd, index_path = tempfile.mkstemp(prefix="aimax-index-")
    os.close(fd)
    env = os.environ.copy()
    env["GIT_INDEX_FILE"] = index_path
    try:
        result = git(env, "read-tree", "HEAD")
        if result.returncode == 0:
            result = git(env, "add", "-A")
        if result.returncode == 0:
            result = git(env, "write-tree")
        if result.returncode:
            print(result.stderr, file=sys.stderr)
            return result.returncode
        print(result.stdout.strip())
        return 0
    finally:
        try:
            os.unlink(index_path)
        except FileNotFoundError:
            pass


if __name__ == "__main__":
    sys.exit(main())
