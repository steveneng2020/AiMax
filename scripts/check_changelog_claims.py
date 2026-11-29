#!/usr/bin/env python3
"""校验更新日记「新增/改进」条目是否真有本版本的代码改动支撑。

为什么需要这道门禁
------------------
2026-11-28~29 发 v1.0.7 时连续犯了两次同类错误，都是「文实不符」：

  第 1 次：把「对话分支 / LaTeX 公式渲染 / 提示词片段管理」写进 v1.0.7 的「新增」。
           实际这三项在 v1.0.0（e275f7a，上游 Nox 基线）就已存在，
           本版根本没碰过它们。
  第 2 次：改成「4 条：三项 P0 + 提示词」。再查后发现三项 P0 里
           对话分支与 LaTeX 都是上游基线，只有提示词入口是本版做的。
           而「运行中插话」还是自己造了一套与既有机制重复的实现。

根因不是笔误，是**查证方法错了**：
  - 只 grep 函数名/字符串资源名 → 该名字在基线里就有，于是误判「已发布」
    或反过来误判「这是新增」。名字存在 ≠ 该版本做了改动。
  - 只看 tag 不看 diff 范围 → 分不清「上游带来的」与「本版写的」。

判据设计
--------
一个条目标题要在日记里以「新增/改进」出现，必须有**本版本提交范围内**
的代码改动能对上。做法：

  1. 取 CHANGELOG 最新版本小节里的条目标题。
  2. 取本版本基线（上一个 tag）到 HEAD 之间改过的源码文件与新增的标识符。
  3. 条目里的**关键词**若在改动集中完全找不到，判为「无改动支撑」。
  4. 关键词全部命中「上游基线已有」的已知符号时，另给提示。

为了让检查可判定，要求写日记时把**稳定标识符**（类名/函数名/字符串资源名）
写进条目的括号里，例如：

    - **对话分支**（forkFromMessage）：……

没有标识符的条目无法自动核对，只报「无法核对」而不判失败——
因为纯文案类改动（改名、换图标）本来就没有新标识符。

用法
----
    python3 scripts/check_changelog_claims.py            # 检查 HEAD
    python3 scripts/check_changelog_claims.py --base v1.0.6
    python3 scripts/check_changelog_claims.py --quiet

退出码：0 通过；1 有「声称新增但无改动支撑」的条目。
"""

import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CHANGELOG = ROOT / "CHANGELOG.md"

VERSION_HEADING = re.compile(r"^##\s+(v[\d.]+(?:-[\w.]+)?)\s*[—–-]\s*(\d{4}-\d{2}-\d{2})\s*$", re.MULTILINE)
# 条目形如：「- **标题**（标识符）：说明」
ITEM_WITH_SYMBOL = re.compile(r"^-\s+\*\*(.+?)\*\*\s*[（(]([^）)]+)[）)]\s*[：:]", re.MULTILINE)
ITEM_ANY = re.compile(r"^-\s+\*\*(.+?)\*\*\s*[：:]", re.MULTILINE)

# 这些分类里的条目是「新能力承诺」，必须有改动支撑。
# 「上游同步」不算——它讲的是合并进来的别人的代码，本来就该在基线之外。
CLAIM_SECTIONS = ("新增", "改进", "优化", "修复")

# 「新增」必须有标识符才能自动核对——这是硬要求。
#
# 为什么只有「新增」强制：「改进/优化/修复」里大量是改名、换图标、改位置，
# 本来就没新标识符（例如「系统规则改名为提示词」）。而「新增」是在向用户
# 承诺多了一样东西，如果连一个可用工具核查的标识符都拿不出来，那它要么
# 是上游早有的，要么根本不存在——两种都必需被拦下。
#
# 2026-11-29 的教训：v1.0.7 写成「新增：对话分支 / LaTeX / 运行中插话」
# 三条，都没写标识符，检查器于是全部归入「无法核对」直接放行。
# 强制后这类模糊描述会当场拦下。
REQUIRE_SYMBOL_SECTIONS = ("新增",)


def run(cmd, **kw):
    return subprocess.run(cmd, cwd=str(ROOT), capture_output=True, text=True, **kw)


def latest_version():
    try:
        text = CHANGELOG.read_text(encoding="utf-8")
    except FileNotFoundError:
        print("[FAIL] 找不到 CHANGELOG.md")
        sys.exit(1)
    headings = list(VERSION_HEADING.finditer(text))
    if not headings:
        print("[FAIL] CHANGELOG.md 里没有 `## vX.Y.Z — YYYY-MM-DD` 格式的版本标题")
        sys.exit(1)
    head = headings[0]
    end = headings[1].start() if len(headings) > 1 else len(text)
    return head.group(1), text[head.end():end]


def previous_tag():
    out = run(["git", "describe", "--tags", "--abbrev=0", "--match", "v[0-9]*", "HEAD^"])
    tag = out.stdout.strip()
    return tag or None


def changed_files(base):
    rng = f"{base}..HEAD" if base else "HEAD"
    out = run(["git", "diff", "--name-only", rng])
    return [f for f in out.stdout.splitlines() if f.strip()]


def added_lines(base):
    rng = f"{base}..HEAD" if base else "HEAD"
    out = run(["git", "diff", "-U0", rng])
    if not out.stdout:
        return ""
    return "\n".join(
        ln for ln in out.stdout.splitlines()
        if ln.startswith("+") and not ln.startswith("+++")
    )


def claim_items(body):
    """按分类切出「新增/改进/优化/修复」下的条目，返回 [(分类, 标题, 标识符或 None)]。"""
    items = []
    section = None
    for line in body.splitlines():
        sec = re.match(r"^###\s+(.+?)\s*$", line)
        if sec:
            section = sec.group(1).strip()
            continue
        if section not in CLAIM_SECTIONS:
            continue
        m = ITEM_WITH_SYMBOL.match(line)
        if m:
            items.append((section, m.group(1).strip(), m.group(2).strip()))
            continue
        m = ITEM_ANY.match(line)
        if m:
            items.append((section, m.group(1).strip(), None))
    return items


def symbols_exist_in_base(symbols, base):
    """某个标识符是否在上一个 tag 里就已存在（存在=不是本版新增）。"""
    if not base:
        return {}
    found = {}
    for sym in symbols:
        out = run(["git", "grep", "-l", sym, base, "--", "app/src"])
        found[sym] = bool(out.stdout.strip())
    return found


def synced_items_missing_source(body: str) -> list[str]:
    """「上游同步」段里每条都必须在括号中注明来源提交号。

    为什么单列一条检查
    ------------------
    2026-11-30 用户翻 v1.0.7 的 Release 页发现：11 条上游条目里有 5 条
    （插件安装进度、会话折叠、多 Key 备注、插件名英文、工具残留清理、
    项目工具对账）没写提交号。读者无法判断这些是谁做的、能不能去上游查。

    上游条目的价值就在「可追溯」：写清 hash，用户与未来的自己都能
    `git show <hash>` 对回去。漏了 hash 等于把别人的功劳讲成自己的。

    判据：段内每个 `- **…**` 行的粗体标题里必须出现 7~40 位十六进制串。
    """
    if "### 上游同步" not in body:
        return []
    seg = body.split("### 上游同步", 1)[1]
    # 到下一个二级标题为止
    seg = seg.split("\n## ", 1)[0]
    missing = []
    for line in seg.splitlines():
        m = re.match(r"^- \*\*(.+?)\*\*", line)
        if not m:
            continue
        title = m.group(1)
        if not re.search(r"（[0-9a-f]{7,40}", title):
            missing.append(title)
    return missing


def main() -> int:
    quiet = "--quiet" in sys.argv
    base = None
    if "--base" in sys.argv:
        i = sys.argv.index("--base")
        base = sys.argv[i + 1] if len(sys.argv) > i + 1 else None
    if base is None:
        base = previous_tag()

    version, body = latest_version()
    items = claim_items(body)

    if not items:
        if not quiet:
            print(f"[PASS] {version} 没有需要核对的新增/改进条目")
        return 0

    synced_missing = synced_items_missing_source(body)
    if synced_missing:
        print(f"[FAIL] {version} 的「上游同步」有 {len(synced_missing)} 条没注明来源提交号：")
        for title in synced_missing:
            print(f"       {title}")
        print()
        print("  上游同步条目必须写到「谁的代码」：在标题括号里补 7 位提交号，")
        print("  如 `- **修复 · 插件名显示英文（7bd2acc）**：…`。")
        print("  漏了它，读者无法判断这是上游带来的还是本项目写的，")
        print("  也没法 `git show <hash>` 对回去。")
        return 1

    files = changed_files(base)
    src_touched = [f for f in files if re.match(r"^app/src/", f)]
    plus = added_lines(base)

    problems = []
    unverified = []
    missing_symbol = []

    for section, title, symbol in items:
        if symbol is None:
            if section in REQUIRE_SYMBOL_SECTIONS:
                missing_symbol.append((section, title))
            else:
                unverified.append((section, title))
            continue

        # 标识符拼写可能带修饰，逐个 substring 检查改动集里是否出现。
        hit = symbol in plus
        if not hit:
            in_base = symbols_exist_in_base([symbol], base).get(symbol, False)
            if in_base:
                problems.append((
                    section, title, symbol,
                    f"「{symbol}」在上一个 tag {base} 里就已存在，本版 diff 里没有新增它"
                ))
            else:
                problems.append((
                    section, title, symbol,
                    f"本版 diff 里找不到「{symbol}」，也没有对应的新增行"
                ))

    if problems or missing_symbol:
        if problems:
            print(f"[FAIL] {version} 的条目缺少改动支撑（基于 {base or 'HEAD'}）：")
            for section, title, symbol, why in problems:
                print(f"       [{section}] {title}")
                print(f"            {why}")
        if missing_symbol:
            print(f"[FAIL] {version} 的「新增」条目没有标识符，无法核对：")
            for section, title in missing_symbol:
                print(f"       [{section}] {title}")
            print("           请在标题后括号里写实现标识符，如 `- **对话分支**（forkFromMessage）：…`")
        print()
        print("  这不是格式问题，是「更新日记说做了、代码里查不到」——")
        print("  用户装完会发现功能本来就有，或者根本没有，两种都算虚报。")
        print()
        print("  两种正确做法：")
        print("    1. 若功能确实早就有 → 从「新增/改进」里删掉该条，或移到「上游同步」")
        print("    2. 若本版确实做了 → 把真实实现的标识符写进条目的括号里，")
        print("       并在本次提交范围内确实存在对应改动")
        return 1

    if not quiet:
        print(f"[PASS] {version} 条目改动支撑核对通过（基于 {base or 'HEAD'}，"
              f"{len(items) - len(unverified)} 条带标识符）")
        if unverified:
            print(f"       另有 {len(unverified)} 条无标识符，无法自动核对：")
            for section, title in unverified:
                print(f"         [{section}] {title}")
            print("       （纯文案/改位置类改动属正常，确认符合事实即可）")
        if not src_touched:
            print("       注意：本版没有改动 app/src 下任何文件")
    return 0


if __name__ == "__main__":
    sys.exit(main())
