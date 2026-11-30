#!/usr/bin/env python3
"""Parse and structurally validate every GitHub Actions workflow; missing PyYAML fails closed."""
from __future__ import annotations
import glob
import sys
from pathlib import Path

try:
    import yaml
except Exception as exc:
    print(f"[FAIL] PyYAML required for workflow validation: {exc}")
    raise SystemExit(1)

problems=[]
files=sorted(glob.glob(".github/workflows/*.yml"))
if not files:
    problems.append("no workflow YAML files found")
for path in files:
    try:
        with open(path,encoding="utf-8") as stream:
            doc=yaml.safe_load(stream)
    except Exception as exc:
        problems.append(f"{path}: invalid YAML: {exc}")
        continue
    if not isinstance(doc,dict) or not isinstance(doc.get("jobs"),dict):
        problems.append(f"{path}: missing jobs mapping")
        continue
    for job_name,job in doc["jobs"].items():
        ids=[step.get("id") for step in (job or {}).get("steps",[]) if isinstance(step,dict) and step.get("id")]
        duplicates=sorted({item for item in ids if ids.count(item)>1})
        if duplicates:
            problems.append(f"{path}:{job_name}: duplicate step IDs {duplicates}")

if problems:
    print("[FAIL] workflow validation:")
    for item in problems: print("  -",item)
    raise SystemExit(1)
print(f"[PASS] {len(files)} workflow files parse; job step IDs are unique")
