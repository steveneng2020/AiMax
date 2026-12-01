#!/usr/bin/env python3
"""把 2026-11-28~29 发 v1.0.7 期间踩过的坑固化成可执行检查。

为什么要有这道门禁
------------------
这一批错误有一个共同形状：**用「名字/关键词存在」代替「实现存在」**，
于是结论方向随机——有时把已经有的说成缺，有时把没有的说成做了。
根因不是疏忽，是查证方法本身不成立。光靠「下次注意」不会改，必须让
错误在提交时就被机器拦下。

收录的坑（每条都对应一次真实事故）
--------------------------------
K1 字符串资源存在 ≠ 功能存在
   v1.0.7 日记把「对话分支 / LaTeX」写成新增，依据是 strings.xml 里有
   chat_fork_title / jlatexmath。实际这两项在 e275f7a（上游 Nox 基线）就有，
   v1.0.0 就发布了。检查方式见 check_changelog_claims.py。

K2 正则搜不到就判定「没有」
   我搜 `tool.*[Dd]uration` 返回空，就断定「AiMax 没有工具耗时字段」。
   实际字段叫 toolMillis，链路完整。→ 本脚本对「缺失」类断言要求多写法覆盖。

K3 重复实现既有能力
   给「运行中插话」新造 steerQueues/enqueueSteer/drainSteer，误判既有 Steer
   只是「轮末排队」。实际既有机制在同一时刻生效且更完整。
   检查方式见 check_duplicate_mechanism.py。

K4 钩子丢执行位导致门禁静默失效
   提交时 git 打印 `hook was ignored because it's not set as executable`，
   pre-commit 根本没跑，新加的两道门禁形同不存在。

K5 把文档目录当成项目本体
   拿 ~/.nox/eta-docs 当「Eta 的文档」做能力对照，它其实是另一个项目
   （WorkBuddy2API）的交接文档。方向从一开始就错。

K6 TODO 不闭环
   任务实际做完了，清单里还挂着 pending，用户看到「8/10 完成」。
   修法在 TodoTool 返回里附未闭环提醒 + 提示词写死收尾要求。

本脚本负责 K4、K5、K6 的自动检查；K1、K3 已由专门脚本覆盖；
K2 体现为下面「缺失断言必须多写法」的提示规则。
"""

import os
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
HOOKS = ROOT / ".githooks"
PROMPTS = ROOT / "app" / "src" / "main" / "assets" / "prompts"


def run(cmd):
    return subprocess.run(cmd, cwd=str(ROOT), capture_output=True, text=True)


class Checker:
    def __init__(self):
        self.fails = []
        self.warns = []
        self.passes = []

    def fail(self, code, msg, detail=""):
        self.fails.append((code, msg, detail))

    def warn(self, code, msg, detail=""):
        self.warns.append((code, msg, detail))

    def ok(self, code, msg):
        self.passes.append((code, msg))


def k4_hook_executable(c: Checker):
    """K4：钩子必须有执行位，否则 git 静默跳过，门禁等于不存在。"""
    required = ["pre-commit", "pre-push", "commit-msg"]
    missing = []
    for name in required:
        path = HOOKS / name
        if not path.exists():
            missing.append(f"{name}（文件不存在）")
        elif not os.access(path, os.X_OK):
            mode = oct(path.stat().st_mode & 0o777)
            missing.append(f"{name}（权限 {mode}，需要可执行）")

    if missing:
        c.fail(
            "K4",
            "git 钩子缺执行位，提交/推送时会静默跳过全部检查",
            "缺：" + "；".join(missing) + "\n"
            "     修复：chmod 755 .githooks/pre-commit .githooks/pre-push .githooks/commit-msg"
        )
    else:
        c.ok("K4", "钩子执行位正常")


def k5_stale_path_references(c: Checker):
    """K5：脚本/文档里引用了不存在或指错项目的路径。"""
    # 只查「把 eta-docs 当成 Eta 本体」这类具体误用
    suspects = []
    for base in ("scripts", "docs"):
        d = ROOT / base
        if not d.exists():
            continue
        for f in d.rglob("*"):
            if f.suffix not in {".py", ".md", ".sh"} or not f.is_file():
                continue
            # 跳过本脚本自身：头部注释里必须引用这个踩坑才能说明为什么有这道检查，
            # 否则 K5 会把自己的说明文字判成违规，形成自指误报。
            if f.name == "check_lessons_learned.py":
                continue
            try:
                text = f.read_text(encoding="utf-8", errors="ignore")
            except OSError:
                continue
            for ln, line in enumerate(text.splitlines(), 1):
                if "eta-docs" in line and ("Eta 的" in line or "Eta的" in line):
                    suspects.append(f"{f.relative_to(ROOT)}:{ln}")

    if suspects:
        c.warn(
            "K5",
            "疑似把 eta-docs 当成 Eta 项目本体（它其实是 WorkBuddy2API 的交接文档）",
            "\n".join("     " + s for s in suspects[:5])
        )
    else:
        c.ok("K5", "未见把文档目录当项目本体的引用")


def k6_todo_closure_rules(c: Checker):
    """K6：todo 闭环要求必须在提示词与工具返回里都存在。"""
    rules = PROMPTS / "10-rules.md"
    problems = []

    if not rules.exists():
        problems.append(f"找不到 {rules.relative_to(ROOT)}")
    else:
        text = rules.read_text(encoding="utf-8")
        if "todo" not in text:
            problems.append("提示词里没有 todo 相关规则")
        else:
            # 必须同时提到「清空」与「闭环/不得带着…结束」这类强制措辞
            has_clear = "清空" in text
            has_closure = ("闭环" in text) or ("不得带着" in text)
            if not has_clear:
                problems.append("提示词缺「完成后清空清单」的要求")
            if not has_closure:
                problems.append("提示词缺收尾闭环的强制措辞（如「不得带着 pending 结束」）")

    tool = ROOT / "app/src/main/java/com/nox/feature/agent/domain/tool/todo/TodoTool.kt"
    if not tool.exists():
        problems.append("找不到 TodoTool.kt")
    else:
        src = tool.read_text(encoding="utf-8")
        if "reminder" not in src:
            problems.append("TodoTool 返回里没有未闭环提醒（reminder）")

    if problems:
        c.fail(
            "K6",
            "任务待办缺少闭环机制，收尾时会挂着 pending 条目",
            "\n".join("     " + p for p in problems)
        )
    else:
        c.ok("K6", "todo 闭环规则齐备")


def k2_missing_claim_interlock(c: Checker):
    """K2：提醒——凡在文档里写「AiMax 没有 X」的结论，必须附检索方式。

    这条无法自动判定对错，只做可见性提醒：把结论列出来，让人有机会反驳。
    """
    hits = []
    for base in ("docs",):
        d = ROOT / base
        if not d.exists():
            continue
        for f in d.rglob("*.md"):
            try:
                text = f.read_text(encoding="utf-8", errors="ignore")
            except OSError:
                continue
            for ln, line in enumerate(text.splitlines(), 1):
                if re.search(r"(AiMax|本项目)\s*(都|完全|确实)?\s*(没有|未实现|缺失)", line):
                    hits.append(f"{f.relative_to(ROOT)}:{ln}: {line.strip()[:80]}")

    if hits:
        c.warn(
            "K2",
            "文档里有「本项目没有 X」类断言，请确认检索方式（换 3 种写法 + 负向对照）",
            "\n".join("     " + h for h in hits[:5])
        )
    else:
        c.ok("K2", "未见易误判的缺失断言")


def main() -> int:
    quiet = "--quiet" in sys.argv
    c = Checker()

    k4_hook_executable(c)
    k5_stale_path_references(c)
    k6_todo_closure_rules(c)
    k2_missing_claim_interlock(c)

    if c.fails:
        print("[FAIL] 历史踩坑检查未通过：")
        for code, msg, detail in c.fails:
            print(f"       [{code}] {msg}")
            if detail:
                print(f"             {detail}")
        print()
        print("  这些不是风格问题，每一条都对应一次真实事故，详见脚本头部注释。")
        return 1

    if not quiet:
        for code, msg in c.passes:
            print(f"[PASS] [{code}] {msg}")
        for code, msg, detail in c.warns:
            print(f"[WARN] [{code}] {msg}")
            if detail:
                print(detail)
    return 0


if __name__ == "__main__":
    sys.exit(main())
