#!/usr/bin/env python3
"""Fail-closed changelog claim and upstream provenance checker.

Input is an explicit Git tree. Production code in that same tree is the only evidence for
self-developed claims. Documentation, changelog text, comments, strings, and tests never count.
"""
from __future__ import annotations

import argparse
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
VERSION_RE = re.compile(r"^##\s+(v\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?)\s*[—–-]\s*(\d{4}-\d{2}-\d{2})\s*$", re.M)
ITEM_WITH_SYMBOL = re.compile(r"^-\s+\*\*(.+?)\*\*\s*[（(]([A-Za-z_][A-Za-z0-9_.,]*)[）)]\s*[：:]", re.M)
ITEM_ANY = re.compile(r"^-\s+\*\*(.+?)\*\*\s*(?:[（(][A-Za-z_][A-Za-z0-9_.]*[）)]\s*)?[：:]", re.M)
SELF_SECTIONS = {"新增", "改进", "优化", "修复"}


def git(*args: str) -> subprocess.CompletedProcess[str]:
    return subprocess.run(["git", *args], cwd=ROOT, text=True, capture_output=True)


def versions(text: str):
    headers = list(VERSION_RE.finditer(text))
    return [(h, text[h.end():headers[i + 1].start() if i + 1 < len(headers) else len(text)])
            for i, h in enumerate(headers)]


def version_key(value: str):
    value = value.removeprefix("v")
    core, _, prerelease = value.partition("-")
    numbers = tuple(int(part) for part in core.split("."))
    # Stable release sorts after its prereleases.
    return numbers, (1, "") if not prerelease else (0, prerelease)


def previous_release_tag(version: str) -> str | None:
    tags = git("tag", "--list", "v*").stdout.splitlines()
    candidates = []
    for tag in tags:
        if not re.fullmatch(r"v\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?", tag):
            continue
        if version_key(tag) < version_key(version):
            candidates.append(tag)
    return max(candidates, key=version_key) if candidates else None


def _read_tree_file(tree: str, path: str) -> str | None:
    result = git("show", f"{tree}:{path}")
    return result.stdout if result.returncode == 0 else None


def _source_evidence(base: str, target: str) -> tuple[set[str], list[str]]:
    diff = git("diff", "--unified=0", base, target, "--", "app/src/main")
    if diff.returncode:
        raise RuntimeError(diff.stderr.strip() or "git diff failed")
    evidence: set[str] = set()
    changed: list[str] = []
    path = ""
    block_comment = triple_string = False

    for raw in diff.stdout.splitlines():
        if raw.startswith("+++ b/"):
            path = raw[6:]
            block_comment = triple_string = False
            if path.startswith("app/src/main/") and path.endswith((".kt", ".java", ".xml")):
                changed.append(path)
            continue
        if not path or not raw.startswith("+") or raw.startswith("+++"):
            continue
        line = raw[1:]
        if path.endswith(".xml"):
            evidence.update(re.findall(r"\bname=\"([A-Za-z_][A-Za-z0-9_]*)\"", line))
            line = re.sub(r"<!--.*?-->", "", line)
            if "<!--" in line:
                line = line.split("<!--", 1)[0]
            line = re.sub(r"\b(?:android|string|tools):[\w-]+\s*=\s*\"[^\"]*\"", "", line)
            evidence.update(re.findall(r"</?([A-Za-z_][A-Za-z0-9_.]*)", line))
            continue
        if not path.endswith((".kt", ".java")):
            continue

        if triple_string:
            if '"""' not in line:
                continue
            line = line.split('"""', 1)[1]
            triple_string = False
        while '"""' in line:
            before, rest = line.split('"""', 1)
            if '"""' not in rest:
                line = before
                triple_string = True
                break
            line = before + rest.split('"""', 1)[1]

        if block_comment:
            if "*/" not in line:
                continue
            line = line.split("*/", 1)[1]
            block_comment = False
        while "/*" in line:
            before, rest = line.split("/*", 1)
            if "*/" not in rest:
                line = before
                block_comment = True
                break
            line = before + rest.split("*/", 1)[1]
        line = re.sub(r'''(?:"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*')''', "", line)
        line = line.split("//", 1)[0]
        evidence.update(re.findall(r"[A-Za-z_][A-Za-z0-9_]*", line))
    return evidence, sorted(set(changed))


def _symbol_in_ref(symbol: str, ref: str) -> bool:
    result = git("grep", "-l", "-F", symbol, ref, "--", "app/src/main/java", "app/src/main/res")
    return result.returncode == 0


def upstream_items(text: str):
    for header, body in versions(text):
        section = None
        for line in body.splitlines():
            heading = re.match(r"^###\s+(.+?)\s*$", line)
            if heading:
                section = heading.group(1).strip()
                continue
            if section == "上游同步":
                item = ITEM_ANY.match(line)
                if item:
                    yield header.group(1), item.group(1)


def validate_upstream(text: str) -> list[str]:
    problems = []
    upstream_ref = "upstream/main"
    if git("rev-parse", "--verify", "-q", f"{upstream_ref}^{{commit}}").returncode:
        return ["缺少 upstream/main ref；来源无法核验，先 fetch upstream，禁止静默放行。"]
    for version, title in upstream_items(text):
        groups = re.findall(r"[（(]([0-9a-f]{7,40}(?:、[0-9a-f]{7,40})*)[）)]", title)
        if not groups:
            problems.append(f"{version} 上游条目缺来源 commit：{title}")
            continue
        for group in groups:
            for short in group.split("、"):
                resolved = git("rev-parse", "--verify", "-q", f"{short}^{{commit}}")
                if resolved.returncode:
                    problems.append(f"{version} 来源 {short} 不存在或不唯一：{title}")
                    continue
                if git("merge-base", "--is-ancestor", resolved.stdout.strip(), upstream_ref).returncode:
                    problems.append(f"{version} 来源 {short} 不属于 {upstream_ref}：{title}")
    return problems


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--base", help="发布基线 tag；默认取 changelog 当前版本之前最新的 release tag")
    parser.add_argument("--tree", default="HEAD", help="必须是待检验的 Git tree-ish，例如 pre-commit 的 index tree")
    parser.add_argument("--quiet", action="store_true")
    args = parser.parse_args()

    text = _read_tree_file(args.tree, "CHANGELOG.md")
    if text is None:
        print(f"[FAIL] 候选 tree {args.tree} 中没有 CHANGELOG.md")
        return 1
    all_versions = versions(text)
    if not all_versions:
        print("[FAIL] CHANGELOG 没有合法 SemVer 版本章节")
        return 1

    latest_header, latest_body = all_versions[0]
    version = latest_header.group(1)
    base = args.base or previous_release_tag(version)
    if base is None:
        print(f"[FAIL] 无法找到 {version} 之前的正式 release tag，拒绝猜测实现基线")
        return 1
    if git("rev-parse", "--verify", "-q", f"{base}^{{commit}}").returncode:
        print(f"[FAIL] 基线 tag 不存在：{base}")
        return 1

    problems = validate_upstream(text)
    section = None
    claims = []
    for line in latest_body.splitlines():
        heading = re.match(r"^###\s+(.+?)\s*$", line)
        if heading:
            section = heading.group(1).strip()
            continue
        if section not in SELF_SECTIONS:
            continue
        any_item = ITEM_ANY.match(line)
        if not any_item:
            continue
        with_symbol = ITEM_WITH_SYMBOL.match(line)
        if not with_symbol:
            problems.append(f"自研条目缺实现标识符 `（name）`：{section}: {any_item.group(1)}")
            continue
        claims.append((section, with_symbol.group(1), with_symbol.group(2).split(",")))

    if claims:
        try:
            evidence, changed = _source_evidence(base, args.tree)
        except RuntimeError as exc:
            print(f"[FAIL] 无法获取候选源码差异：{exc}")
            return 1
        for category, title, symbols in claims:
            for symbol in symbols:
                if symbol not in evidence:
                    if _symbol_in_ref(symbol, base):
                        problems.append(f"{category}「{title}」标识符 {symbol} 在 {base} 已存在，不能作为本版改动证明")
                    else:
                        problems.append(f"{category}「{title}」标识符 {symbol} 不在生产源码增量中")
        if not changed:
            problems.append("有自研日记条目，但版本基线到候选 tree 没有生产源码修改")

    if problems:
        print("[FAIL] 更新日记/门禁来源校验：")
        for problem in problems:
            print(f"  - {problem}")
        return 1
    if not args.quiet:
        print(f"[PASS] {version} 自研条目仅由 {base}..{args.tree} 生产源码证明；所有历史上游来源有效")
    return 0


if __name__ == "__main__":
    sys.exit(main())
