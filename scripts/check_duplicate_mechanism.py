#!/usr/bin/env python3
"""校验本次改动没有与既有机制重复实现同一能力。

为什么需要这道门禁
------------------
2026-11-29 发 v1.0.7 时，我给「运行中插话」新造了一套实现
（steerQueues / enqueueSteer / drainSteer），理由是当时判断
「既有的 Steer 只是轮末排队，不是轮间注入，所以要新增」。

判断错了。真实情况是：既有实现（interjectQueuedRequest +
AgentNotificationCenter + StatefulAgentWorkflow 里的 batchResults 注入）
本来就在「本批工具结束后、下一轮 LLM 调用前」生效，与新实现落在**同一时刻**。
新实现反而少了附件携带、isUserInterjection 标记、气泡提示、可撤回。

根因不是「没想到去查」，是**按名字查**：
  - 搜 "Steer" 找到 _queuedRequests，看到"排队"就认定没有注入
  - 没读真正的注入点（eventInjector.inject 那段）
  - 名字不同、机制同源，于是重复造轮子

判据设计
--------
两类信号，命中即报：

  A. 新增的队列/状态容器与既有容器并存
     新增一个 private val xxxQueue/Map/Deque，而同类能力已有别的容器，
     且两者都在同一个类里被写入 → 几乎必然是两套并行机制。

  B. 新增的「注入/插队/排队」类方法名与既有方法语义重叠
     新增方法名里含 steer/inject/interject/queue 等词，而同文件已有
     其它含同类词的方法 → 提示人工确认是否重复。

这道门禁只做**提示**（退出码 0），不硬拦——因为确实存在合法的第二套队列。
但只要它打印出来，就必须在提交信息里说明为什么不是重复实现。
"""

import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

# 表达「队列 / 待处理状态」的字段名片段
QUEUE_HINTS = ("Queue", "Queues", "Deque", "ArrayDeque", "MutableStateFlow<Map<String, List<")

# 表达「插话 / 注入 / 插队」的语义词
SEMANTIC_WORDS = ("steer", "interject", "inject", "enqueue", "queue", "interrupt")


def run(cmd):
    return subprocess.run(cmd, cwd=str(ROOT), capture_output=True, text=True)


def base_tag():
    out = run(["git", "describe", "--tags", "--abbrev=0", "--match", "v[0-9]*", "HEAD^"])
    return out.stdout.strip() or "HEAD~1"


def added_lines(base):
    out = run(["git", "diff", "-U0", f"{base}..HEAD", "--", "app/src"])
    files = {}
    cur = None
    for line in out.stdout.splitlines():
        if line.startswith("+++ b/"):
            cur = line[6:]
            files.setdefault(cur, [])
        elif line.startswith("+") and not line.startswith("+++") and cur:
            files[cur].append(line[1:])
    return files


def existing_symbols(base, path):
    out = run(["git", "show", f"{base}:{path}"])
    return out.stdout


def main() -> int:
    base = base_tag()
    files = added_lines(base)
    if not files:
        print(f"[PASS] 相对 {base} 没有 app/src 改动，跳过重复实现检查")
        return 0

    warnings = []

    for path, lines in files.items():
        if not path.endswith(".kt"):
            continue
        plus = "\n".join(lines)
        old = existing_symbols(base, path)

        # A. 新增队列容器，且该类里已有别的队列容器
        new_containers = []
        for ln in lines:
            m = re.search(r"(?:private\s+)?val\s+(\w+)\s*[=:]\s*.*(ArrayDeque|Deque|mutableMapOf<String, ArrayDeque)", ln)
            if m:
                new_containers.append(m.group(1))

        if new_containers:
            old_containers = re.findall(r"val\s+(\w+)\s*[=:]\s*.*(?:ArrayDeque|Deque)", old)
            if old_containers:
                warnings.append((
                    path,
                    f"新增队列容器 {new_containers}，而该文件已有 {old_containers}",
                    "两套队列并存通常意味着同一能力被实现了两遍"
                ))

        # B. 新增语义方法，而同文件已有同类方法
        new_methods = []
        for ln in lines:
            m = re.match(r"\s*(?:private\s+|internal\s+|public\s+)?(?:suspend\s+)?fun\s+(\w+)", ln)
            if m and any(w in m.group(1).lower() for w in SEMANTIC_WORDS):
                new_methods.append(m.group(1))

        if new_methods:
            old_methods = re.findall(r"fun\s+(\w+)", old)
            overlapping = [
                m for m in old_methods
                if any(w in m.lower() for w in SEMANTIC_WORDS)
            ]
            if overlapping:
                warnings.append((
                    path,
                    f"新增方法 {new_methods} 与该文件既有方法 {overlapping[:5]} 语义重叠",
                    "先确认既有方法是否已覆盖该能力，再决定要不要新增"
                ))

    if not warnings:
        print(f"[PASS] 相对 {base} 未发现重复实现信号")
        return 0

    print(f"[WARN] 相对 {base} 发现可能的重复实现：")
    for path, what, why in warnings:
        print(f"       {path}")
        print(f"         {what}")
        print(f"         → {why}")
    print()
    print("  这道检查只提示不拦截，但请在提交信息里说明为什么不是重复实现。")
    print("  2026-11-29 的教训：新增 steerQueues 与既有的 _queuedRequests 并存，")
    print("  实际既有机制已在同一时刻生效，新实现是多余且更弱的一份。")
    return 0


if __name__ == "__main__":
    sys.exit(main())
