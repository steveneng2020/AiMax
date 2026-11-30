#!/usr/bin/env python3
"""Single fail-closed entry point for static, release, and optional test gates."""
from __future__ import annotations
import argparse
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
WORKFLOW_GATE_PYTHON = ROOT / ".venv-gate" / "bin" / "python"
REQUIRED = [
    "scripts/check_gate_contract.py", "scripts/check_secrets.py", "scripts/check_changelog_date.py",
    "scripts/check_changelog_ready.py", "scripts/check_release_metadata.py",
    "scripts/check_changelog_claims.py", "scripts/check_duplicate_mechanism.py",
    "scripts/check_lessons_learned.py", "scripts/check_migrations.py",
    "scripts/check_ui_tokens.py", "scripts/gen-readme-highlights.py",
    "scripts/check_doc_xref.py", "scripts/check_doc_mirror.py",
    "scripts/check_readme_parity.py", "scripts/check_doc_consistency.py",
    "scripts/check_workflows.py",
]


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--tree", help="exact source snapshot to validate; default snapshots the worktree")
    parser.add_argument("--ci", action="store_true")
    parser.add_argument("--compile", action="store_true", help="run the universal debug smoke compile")
    parser.add_argument("--tests", action="store_true", help="run Android unit tests after static checks")
    parser.add_argument("--artifact", action="store_true", help="require archived APK matching the candidate tree")
    parser.add_argument("--archive", help="APK archive directory; defaults to workspace/build-output")
    args = parser.parse_args()
    if not args.ci and not WORKFLOW_GATE_PYTHON.is_file():
        print("[FAIL] workflow parser environment missing; run python3 -m venv .venv-gate && .venv-gate/bin/pip install -r scripts/requirements-gate.txt")
        return 1

    if args.tree is None:
        snapshot = subprocess.run([sys.executable, "scripts/snapshot_tree.py"], cwd=ROOT, text=True, capture_output=True)
        if snapshot.returncode:
            print(snapshot.stderr or snapshot.stdout)
            return snapshot.returncode
        args.tree = snapshot.stdout.strip()

    missing = [p for p in REQUIRED if not (ROOT / p).is_file()]
    if missing:
        print("[FAIL] Mandatory quality checker missing; refusing to skip:")
        for path in missing:
            print(f"  - {path}")
        return 1

    checks = [
        ("gate contract", [sys.executable, "scripts/check_gate_contract.py"] + (["--ci"] if args.ci else []) + ["--tree", args.tree] + ([] if args.ci else ["--require-local-hooks"])),
        ("tracked secret scan", [sys.executable, "scripts/check_secrets.py", "--tree", args.tree]),
        ("release dates", [sys.executable, "scripts/check_changelog_date.py", "--tree", args.tree]),
        ("release metadata/archive dates", [sys.executable, "scripts/check_release_metadata.py", "--tree", args.tree]),
        ("changelog format", [sys.executable, "scripts/check_changelog_ready.py", "--tree", args.tree]),
        ("changelog source/provenance", [sys.executable, "scripts/check_changelog_claims.py", "--tree", args.tree]),
        ("duplicate mechanisms", [sys.executable, "scripts/check_duplicate_mechanism.py", "--tree", args.tree]),
        ("historical regression rules", [sys.executable, "scripts/check_lessons_learned.py"]),
        ("database migrations", [sys.executable, "scripts/check_migrations.py"]),
        ("UI tokens", [sys.executable, "scripts/check_ui_tokens.py"]),
        ("README sync", [sys.executable, "scripts/gen-readme-highlights.py", "--check"]),
        ("document references", [sys.executable, "scripts/check_doc_xref.py"]),
        ("document mirrors", [sys.executable, "scripts/check_doc_mirror.py"]),
        ("README parity", [sys.executable, "scripts/check_readme_parity.py"]),
        ("document consistency", [sys.executable, "scripts/check_doc_consistency.py"]),
        ("workflow YAML and step IDs", [str(Path(sys.executable) if args.ci else WORKFLOW_GATE_PYTHON), "scripts/check_workflows.py"]),
    ]
    if args.artifact:
        checks.insert(1, ("candidate APK/changelog identity", [sys.executable, "scripts/check_pushed_apk.py", "--tree", args.tree, "--archive", (args.archive or str(Path.home() / "workspace/build-output"))]))

    failures = []
    for label, command in checks:
        print(f"\n== {label} ==", flush=True)
        result = subprocess.run(command, cwd=ROOT, text=True, capture_output=True)
        output = result.stdout + result.stderr
        if output:
            print(output, end="" if output.endswith("\n") else "\n")
        if label in {"duplicate mechanisms", "historical regression rules"} and "[WARN]" in output:
            result.returncode = result.returncode or 1
            print(f"[FAIL] {label}: warning requires human review; warning-only success is prohibited")
        if result.returncode:
            failures.append(label)
            print(f"[FAIL] {label} exit={result.returncode}")
        else:
            print(f"[PASS] {label}")

    if args.compile:
        label = "Universal debug smoke compile"
        print(f"\n== {label} ==", flush=True)
        result = subprocess.run(["sh", "gradlew", ":app:compileUniversalDebugKotlin", "--offline"], cwd=ROOT, text=True, capture_output=True)
        output = result.stdout + result.stderr
        if output:
            print(output[-12000:])
        if result.returncode:
            failures.append(label)
            print(f"[FAIL] {label} exit={result.returncode}")
        else:
            print(f"[PASS] {label}")

    if args.tests:
        label = "Android unit tests"
        print(f"\n== {label} ==", flush=True)
        result = subprocess.run(["sh", "gradlew", ":app:testUniversalDebugUnitTest", "--offline"], cwd=ROOT, text=True, capture_output=True)
        output = result.stdout + result.stderr
        if output:
            print(output[-12000:])
        if result.returncode:
            failures.append(label)
            print(f"[FAIL] {label} exit={result.returncode}")
        else:
            print(f"[PASS] {label}")

    if failures:
        print("\nQUALITY GATE FAILED: " + ", ".join(failures))
        return 1
    print("\nQUALITY GATE PASSED")
    return 0


if __name__ == "__main__":
    sys.exit(main())
