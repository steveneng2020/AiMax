#!/usr/bin/env python3
"""Detect likely duplicate implementations in the candidate release diff.

A match is not automatically a bug, but it is a mandatory review stop, never a green warning.
"""
from __future__ import annotations
import argparse
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SEMVER = re.compile(r"v(\d+)\.(\d+)\.(\d+)(?:-([0-9A-Za-z.-]+))?")
SEMANTIC_WORDS = ("steer", "interject", "inject", "enqueue", "queue", "interrupt")


def run(*args):
    return subprocess.run(["git", *args], cwd=ROOT, capture_output=True, text=True)


def key(tag):
    match = SEMVER.fullmatch(tag)
    if not match:
        return None
    major, minor, patch, pre = match.groups()
    return (int(major), int(minor), int(patch), 1 if pre is None else 0, pre or "")


def prior_release(target):
    changelog = run("show", f"{target}:CHANGELOG.md")
    if changelog.returncode:
        return None
    current_match = re.search(r"^##\s+(v\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?)", changelog.stdout, re.M)
    if not current_match:
        return None
    current = current_match.group(1)
    candidates = []
    for tag in run("tag", "--list", "v*").stdout.splitlines():
        tag_key = key(tag)
        if tag_key is not None and tag_key < key(current):
            candidates.append((tag_key, tag))
    return max(candidates)[1] if candidates else None


def added_lines(base, tree):
    out = run("diff", "-U0", base, tree, "--", "app/src")
    if out.returncode:
        raise RuntimeError(out.stderr.strip())
    files = {}
    current = None
    for line in out.stdout.splitlines():
        if line.startswith("+++ b/"):
            current = line[6:]
            files.setdefault(current, [])
        elif line.startswith("+") and not line.startswith("+++") and current:
            files[current].append(line[1:])
    return files


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--base")
    parser.add_argument("--tree", default="HEAD")
    args = parser.parse_args()
    base = args.base or prior_release(args.tree)
    if not base:
        print("[FAIL] 无法确定前一正式版本基线，重复机制检查拒绝猜测")
        return 1
    try:
        files = added_lines(base, args.tree)
    except RuntimeError as exc:
        print(f"[FAIL] 无法读取 {base}..{args.tree}：{exc}")
        return 1
    findings = []
    for path, lines in files.items():
        if not path.endswith(".kt"):
            continue
        previous = run("show", f"{base}:{path}")
        old = previous.stdout if previous.returncode == 0 else ""
        new_containers = []
        for line in lines:
            match = re.search(r"(?:private\s+)?val\s+(\w+)\s*[=:]\s*.*(ArrayDeque|Deque|mutableMapOf<String, ArrayDeque)", line)
            if match:
                new_containers.append(match.group(1))
        old_containers = re.findall(r"val\s+(\w+)\s*[=:]\s*.*(?:ArrayDeque|Deque)", old)
        if new_containers and old_containers:
            findings.append((path, f"新增队列 {new_containers}，同文件已有 {old_containers}"))
        new_methods = []
        for line in lines:
            match = re.match(r"\s*(?:private\s+|internal\s+|public\s+)?(?:suspend\s+)?fun\s+(\w+)", line)
            if match and any(word in match.group(1).lower() for word in SEMANTIC_WORDS):
                new_methods.append(match.group(1))
        old_methods = re.findall(r"fun\s+(\w+)", old)
        overlap = [method for method in old_methods if any(word in method.lower() for word in SEMANTIC_WORDS)]
        if new_methods and overlap:
            findings.append((path, f"新增方法 {new_methods} 与既有方法 {overlap[:5]} 可能重叠"))
    if findings:
        print(f"[FAIL] {base}..{args.tree} 有重复机制信号，必须检查调用链和实际生效时点：")
        for path, finding in findings:
            print(f"  - {path}: {finding}")
        print("检查器只负责触发审查，不能证明无重复；无确认记录不得放行。")
        return 1
    print(f"[PASS] {base}..{args.tree} 未命中重复机制启发式")
    return 0


if __name__ == "__main__":
    sys.exit(main())
