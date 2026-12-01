from __future__ import annotations

import importlib.util
import subprocess
import sys
import tempfile
import unittest
from unittest import mock
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


def load(name: str):
    spec = importlib.util.spec_from_file_location(name, ROOT / "scripts" / f"{name}.py")
    module = importlib.util.module_from_spec(spec)
    assert spec and spec.loader
    spec.loader.exec_module(module)
    return module


class ReleaseMetadataTests(unittest.TestCase):
    def test_only_semver_tags_are_accepted(self):
        about = (ROOT / "app/src/main/java/com/nox/feature/settings/presentation/component/AboutSection.kt").read_text(encoding="utf-8")
        self.assertIn("semVer.matches(it)", about)
        self.assertIn("pre-merge-upstream", about)

    def test_historical_release_dates_are_valid_and_ordered(self):
        checker = load("check_release_metadata")
        text = (ROOT / "CHANGELOG.md").read_text(encoding="utf-8")
        entries = checker.entries(text)
        self.assertEqual("v1.0.8", entries[0][0])
        self.assertEqual("2026-12-01", str(entries[0][1]))
        self.assertEqual("2026-11-30", str(dict(entries)["v1.0.7"]))
        self.assertEqual("2026-11-23", str(dict(entries)["v1.0.1"]))

    def test_historical_dates_do_not_move_when_code_commits_change(self):
        checker = load("check_release_metadata")
        entry = checker.entries("## v1.0.0 — 2026-11-21\n")[0]
        self.assertEqual("2026-11-21", str(entry[1]))

    def test_archive_filename_must_match_release_date(self):
        checker = load("check_release_metadata")
        entries = [("v1.0.7", checker.date(2026, 11, 30))]
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory)
            (path / "AiMax-arm64-v8a-1.0.7-release-notes-20261129.apk").touch()
            errors = checker.validate_archive(entries, path)
            self.assertEqual(1, len(errors))
            self.assertIn("20261130", errors[0])


class ChangelogCheckerTests(unittest.TestCase):
    def test_markers_after_bold_title_are_recognized(self):
        checker = load("check_changelog_claims")
        match = checker.ITEM_WITH_SYMBOL.match("- **Title**（symbolName）：detail")
        self.assertIsNotNone(match)
        self.assertEqual(("Title", "symbolName"), match.groups())

    def test_release_tag_hash_must_be_real_upstream_commit(self):
        checker = load("check_changelog_claims")
        text = "## v9.9.9 — 2026-11-30\n### 上游同步\n- **Feature（deadbee）**：detail\n"
        errors = checker.validate_upstream(text)
        self.assertTrue(errors)
        self.assertIn("不存在", errors[0])

    def test_changelog_only_text_cannot_be_source_evidence(self):
        checker = load("check_changelog_claims")
        with tempfile.TemporaryDirectory() as directory:
            repo = Path(directory)
            subprocess.run(["git", "init", "-q", "-b", "main"], cwd=repo, check=True)
            subprocess.run(["git", "config", "user.email", "test@example.invalid"], cwd=repo, check=True)
            subprocess.run(["git", "config", "user.name", "Test"], cwd=repo, check=True)
            source = repo / "app/src/main/java/Feature.kt"
            source.parent.mkdir(parents=True)
            source.write_text("package test\nclass Existing\n", encoding="utf-8")
            (repo / "CHANGELOG.md").write_text("base\n", encoding="utf-8")
            subprocess.run(["git", "add", "."], cwd=repo, check=True)
            subprocess.run(["git", "commit", "-qm", "base"], cwd=repo, check=True)
            base = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=repo, text=True).strip()
            (repo / "CHANGELOG.md").write_text("Added FakeImplementation\n", encoding="utf-8")
            subprocess.run(["git", "add", "CHANGELOG.md"], cwd=repo, check=True)
            subprocess.run(["git", "commit", "-qm", "docs only"], cwd=repo, check=True)
            tip = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=repo, text=True).strip()
            checker.ROOT = repo
            evidence, changed = checker._source_evidence(base, tip)
            self.assertNotIn("FakeImplementation", evidence)
            self.assertEqual([], changed)


class OptionalHostMirrorTests(unittest.TestCase):
    def test_unreadable_host_handoff_directory_does_not_fail_repo_xrefs(self):
        checker = load("check_doc_xref")
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "CLAUDE.md").write_text("### 3.1 Example\\nSee 3.1.\\n", encoding="utf-8")
            checker.CLAUDE = root / "CLAUDE.md"
            handoff = Path("/root/workspace/交接程序")
            original = Path.is_dir
            def guarded(path):
                if path == handoff:
                    raise PermissionError("runner cannot stat host mirror")
                return original(path)
            with mock.patch.object(Path, "is_dir", guarded):
                self.assertEqual(0, checker.main())

    def test_unreadable_host_docs_directory_is_treated_as_absent(self):
        checker = load("check_doc_mirror")
        original = Path.is_dir
        docs = Path("/root/workspace/docs")
        def guarded(path):
            if path == docs:
                raise PermissionError("runner cannot stat host docs")
            return original(path)
        with mock.patch.object(Path, "is_dir", guarded):
            self.assertEqual(0, checker.main())


class PushRangeTests(unittest.TestCase):
    def test_multiple_refs_aggregate_paths_and_keep_per_ref_artifact_classification(self):
        helper = ROOT / "scripts/push_ref_paths.py"
        zero = "0" * 40
        with tempfile.TemporaryDirectory() as directory:
            repo = Path(directory)
            subprocess.run(["git", "init", "-q", "-b", "main"], cwd=repo, check=True)
            subprocess.run(["git", "config", "user.email", "test@example.invalid"], cwd=repo, check=True)
            subprocess.run(["git", "config", "user.name", "Test"], cwd=repo, check=True)
            (repo / "README.md").write_text("base\n", encoding="utf-8")
            subprocess.run(["git", "add", "."], cwd=repo, check=True)
            subprocess.run(["git", "commit", "-qm", "base"], cwd=repo, check=True)
            base = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=repo, text=True).strip()
            subprocess.run(["git", "update-ref", "refs/remotes/origin/main", base], cwd=repo, check=True)

            subprocess.run(["git", "checkout", "-qb", "feature-a"], cwd=repo, check=True)
            prod = repo / "app/src/main/Feature.kt"
            prod.parent.mkdir(parents=True)
            prod.write_text("class Feature\n", encoding="utf-8")
            subprocess.run(["git", "add", "."], cwd=repo, check=True)
            subprocess.run(["git", "commit", "-qm", "production change"], cwd=repo, check=True)
            tip_a = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=repo, text=True).strip()

            subprocess.run(["git", "checkout", "-qb", "feature-b", base], cwd=repo, check=True)
            (repo / "docs.txt").write_text("documentation\n", encoding="utf-8")
            subprocess.run(["git", "add", "."], cwd=repo, check=True)
            subprocess.run(["git", "commit", "-qm", "docs only"], cwd=repo, check=True)
            tip_b = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=repo, text=True).strip()
            rows = (f"refs/heads/a {tip_a} refs/heads/a {zero}\n"
                    f"refs/heads/b {tip_b} refs/heads/b {zero}\n")

            def run(flag: str, input_text: str = rows):
                return subprocess.run([sys.executable, str(helper), "origin", flag], cwd=repo,
                                      input=input_text, text=True, capture_output=True)

            all_tips = run("--quality-tips")
            self.assertEqual(0, all_tips.returncode, all_tips.stderr)
            self.assertEqual({tip_a, tip_b}, set(all_tips.stdout.split()))
            artifacts = run("--artifact-tips")
            self.assertEqual(0, artifacts.returncode, artifacts.stderr)
            self.assertEqual({tip_a}, set(artifacts.stdout.split()))
            paths = run("--paths")
            self.assertEqual(0, paths.returncode, paths.stderr)
            self.assertTrue({"app/src/main/Feature.kt", "docs.txt"}.issubset(set(paths.stdout.split())))

            same_tree_tag = f"refs/tags/v1.0.7 {tip_a} refs/tags/v1.0.7 {zero}\n"
            tag_tips = run("--quality-tips", same_tree_tag)
            self.assertEqual(0, tag_tips.returncode, tag_tips.stderr)
            self.assertEqual({tip_a}, set(tag_tips.stdout.split()))
            deletion = f"refs/heads/old {zero} refs/heads/old {base}\n"
            deleted = run("--quality-tips", deletion)
            self.assertEqual(0, deleted.returncode, deleted.stderr)
            self.assertEqual("", deleted.stdout.strip())
            empty = run("--quality-tips", "")
            self.assertEqual(2, empty.returncode)

    def test_new_branch_checks_committed_files_not_dirty_worktree(self):
        helper = ROOT / "scripts/push_ref_paths.py"
        with tempfile.TemporaryDirectory() as directory:
            repo = Path(directory)
            subprocess.run(["git", "init", "-q", "-b", "main"], cwd=repo, check=True)
            subprocess.run(["git", "config", "user.email", "test@example.invalid"], cwd=repo, check=True)
            subprocess.run(["git", "config", "user.name", "Test"], cwd=repo, check=True)
            (repo / "README.md").write_text("base\n", encoding="utf-8")
            subprocess.run(["git", "add", "README.md"], cwd=repo, check=True)
            subprocess.run(["git", "commit", "-qm", "base"], cwd=repo, check=True)
            main_sha = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=repo, text=True).strip()
            subprocess.run(["git", "update-ref", "refs/remotes/origin/main", main_sha], cwd=repo, check=True)
            subprocess.run(["git", "checkout", "-qb", "feature"], cwd=repo, check=True)
            secret = repo / "app/src/main/local.properties"
            secret.parent.mkdir(parents=True)
            secret.write_text("secret\n", encoding="utf-8")
            subprocess.run(["git", "add", str(secret)], cwd=repo, check=True)
            subprocess.run(["git", "commit", "-qm", "feature"], cwd=repo, check=True)
            tip = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=repo, text=True).strip()
            (repo / "README.md").write_text("dirty-only\n", encoding="utf-8")
            line = f"refs/heads/feature {tip} refs/heads/feature {'0' * 40}\n"
            result = subprocess.run([sys.executable, str(helper), "origin"], cwd=repo, input=line,
                                    text=True, capture_output=True)
            self.assertEqual(0, result.returncode, result.stderr)
            self.assertIn("app/src/main/local.properties", result.stdout.splitlines())
            self.assertNotIn("README.md", result.stdout.splitlines())


if __name__ == "__main__":
    unittest.main()
