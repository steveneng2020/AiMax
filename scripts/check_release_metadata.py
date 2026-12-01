#!/usr/bin/env python3
"""Validate the single source of truth for release dates and archived APK names.

The current published build date is stored in CHANGELOG.md. CI asset names and the in-app
history derive from this date, never the runner UTC clock or a later commit date. Republishing
one version updates only that version's date.
"""
from __future__ import annotations

import argparse
import re
import subprocess
import sys
from datetime import date, datetime, timedelta, timezone
from pathlib import Path
from zoneinfo import ZoneInfo, ZoneInfoNotFoundError

ROOT = Path(__file__).resolve().parent.parent
CHANGELOG = ROOT / "CHANGELOG.md"
HEADER = re.compile(r"^## (v\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?) — (\d{4}-\d{2}-\d{2})\s*$", re.M)
ARCHIVE = re.compile(
    r"^AiMax-(?:arm64-v8a|universal|x86_64)(?:\+[a-z0-9_-]+)*-"
    r"(\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?)-release-.+-(\d{8})\.apk$"
)


def entries(text: str):
    out = []
    seen = set()
    for m in HEADER.finditer(text):
        tag, raw_date = m.groups()
        if tag in seen:
            raise ValueError(f"CHANGELOG 重复版本标题：{tag}")
        seen.add(tag)
        try:
            parsed = date.fromisoformat(raw_date)
        except ValueError as exc:
            raise ValueError(f"{tag} 日期非法：{raw_date}") from exc
        out.append((tag, parsed))
    if not out:
        raise ValueError("CHANGELOG 没有可解析的正式版本标题")
    return out


def validate_archive(items, archive_dir: Path):
    if not archive_dir.is_dir():
        return []
    dates = {tag.removeprefix("v"): day.strftime("%Y%m%d") for tag, day in items}
    errors = []
    for apk in sorted(archive_dir.glob("*.apk")):
        match = ARCHIVE.match(apk.name)
        if not match:
            continue
        version, asset_date = match.groups()
        expected = dates.get(version)
        if expected is None:
            errors.append(f"归档包 {apk.name} 的版本不在 CHANGELOG 中")
        elif asset_date != expected:
            errors.append(
                f"{apk.name} 日期为 {asset_date}，CHANGELOG 对应 {version} 发布日为 {expected}"
            )
    return errors


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("archive_dir", nargs="?", default=str(Path.home() / "workspace/build-output"))
    parser.add_argument("--tree", help="validate the exact staged/CI tree")
    args = parser.parse_args()
    try:
        if args.tree:
            proc = subprocess.run(["git", "show", f"{args.tree}:{CHANGELOG.name}"], cwd=ROOT, text=True, capture_output=True)
            if proc.returncode:
                raise ValueError(f"{args.tree} 中找不到 {CHANGELOG.name}")
            text = proc.stdout
        else:
            text = CHANGELOG.read_text(encoding="utf-8")
        items = entries(text)
    except (OSError, ValueError) as exc:
        print(f"[FAIL] 发布日期数据无效：{exc}")
        return 1

    errors = []
    try:
        today = datetime.now(ZoneInfo("Asia/Shanghai")).date()
    except ZoneInfoNotFoundError:
        # Minimal containers may omit tzdata. China has been fixed at UTC+8 since 1991.
        today = (datetime.now(timezone.utc) + timedelta(hours=8)).date()
    for tag, day in items:
        if day > today:
            errors.append(f"{tag} 发布日 {day} 晚于今天 {today}")

    archive_dir = Path(args.archive_dir)
    errors.extend(validate_archive(items, archive_dir))
    if errors:
        print("[FAIL] 发布日期/归档名不一致：")
        for error in errors:
            print(f"  - {error}")
        print("发布日期以 CHANGELOG 对应版本标题为唯一事实源；修正源后重建并重新归档 APK。")
        return 1

    print(f"[PASS] {len(items)} 个版本发布日期有效；归档 APK 日期与 CHANGELOG 一致")
    return 0


if __name__ == "__main__":
    sys.exit(main())
