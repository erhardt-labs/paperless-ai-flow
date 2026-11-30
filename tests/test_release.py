import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
import xml.etree.ElementTree as ET


ROOT = Path(__file__).resolve().parents[1]
class ReleaseScriptTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        base = Path(self.tmp.name)
        self.repo = base / "repo"
        self.remote = base / "remote.git"
        self.home = base / "home"
        self.home.mkdir()
        self.bin = base / "bin"
        self.bin.mkdir()
        self.env = {
            "PATH": f"{self.bin}:{os.defpath}",
            "HOME": str(self.home),
            "GIT_CONFIG_NOSYSTEM": "1",
            "GIT_CONFIG_GLOBAL": os.devnull,
            "GIT_TERMINAL_PROMPT": "0",
            "PYTHONNOUSERSITE": "1",
        }
        self.run_cmd("git", "init", "--bare", str(self.remote), cwd=base)
        self.run_cmd("git", "init", "-b", "main", str(self.repo), cwd=base)
        self.git("config", "user.name", "Release Test")
        self.git("config", "user.email", "release@example.invalid")
        (self.repo / "scripts").mkdir()
        shutil.copy(ROOT / "scripts/release.sh", self.repo / "scripts/release.sh")
        for module in ("app", "paperless-ngx-client"):
            (self.repo / module).mkdir()
        pom_paths = ("pom.xml", "app/pom.xml", "paperless-ngx-client/pom.xml")
        for path in pom_paths:
            shutil.copy(ROOT / path, self.repo / path)
        current_version = ET.parse(self.repo / "pom.xml").getroot().findtext(
            "{http://maven.apache.org/POM/4.0.0}version"
        )
        for path in pom_paths:
            pom = self.repo / path
            pom.write_text(
                pom.read_text().replace(
                    f"<version>{current_version}</version>",
                    "<version>0.0.0-SNAPSHOT</version>",
                )
            )
        self.write_executable(
            self.repo / "mvnw",
            """#!/usr/bin/env python3
import pathlib, sys
import xml.etree.ElementTree as ET
version = next(arg.split("=", 1)[1] for arg in sys.argv if arg.startswith("-DnewVersion="))
old = ET.parse("pom.xml").getroot().findtext("{http://maven.apache.org/POM/4.0.0}version")
for name in ("pom.xml", "app/pom.xml", "paperless-ngx-client/pom.xml"):
    path = pathlib.Path(name)
    path.write_text(path.read_text().replace(f"<version>{old}</version>", f"<version>{version}</version>"))
""",
        )
        self.set_month("2026.11")
        self.git("add", ".")
        self.git("commit", "-m", "Initial")
        self.git("remote", "add", "origin", str(self.remote))
        self.git("push", "-u", "origin", "main")

    def write_executable(self, path, text):
        path.write_text(text)
        path.chmod(0o755)

    def set_month(self, month):
        self.write_executable(self.bin / "date", f"#!/bin/sh\nprintf '%s\\n' '{month}'\n")

    def run_cmd(self, *args, cwd=None, check=True):
        return subprocess.run(
            args, cwd=cwd or self.repo, env=self.env, text=True,
            stdout=subprocess.PIPE, stderr=subprocess.PIPE, check=check,
        )

    def git(self, *args):
        return self.run_cmd("git", *args).stdout.strip()

    def release(self, check=True):
        return self.run_cmd("bash", "scripts/release.sh", check=check)

    def test_selects_highest_local_or_remote_tag_and_pushes_atomically(self):
        self.git("tag", "2026.11.4")
        self.git("push", "origin", "refs/tags/2026.11.4")
        self.git("tag", "-d", "2026.11.4")
        self.git("tag", "2026.11.6")
        self.git("tag", "2026.10.99")
        self.release()
        self.assertEqual(self.git("log", "-1", "--format=%s"), "build: release v2026.11.7")
        self.assertEqual(self.git("rev-parse", "HEAD"), self.git("rev-parse", "2026.11.7"))
        remote_refs = self.git("ls-remote", "--refs", "origin")
        self.assertIn("refs/tags/2026.11.7", remote_refs)
        self.assertIn(f"{self.git('rev-parse', 'HEAD')}\trefs/heads/main", remote_refs)
        for path in ("pom.xml", "app/pom.xml", "paperless-ngx-client/pom.xml"):
            self.assertIn("2026.11.7", (self.repo / path).read_text())

    def test_first_release_of_month_starts_at_one(self):
        self.git("tag", "2026.11.8")
        self.set_month("2026.12")
        self.release()
        self.assertEqual(self.git("describe", "--exact-match", "--tags", "HEAD"), "2026.12.1")

    def test_dirty_worktree_blocks_before_modification(self):
        (self.repo / "untracked.txt").write_text("untracked")
        before = self.git("rev-parse", "HEAD")
        result = self.release(check=False)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("uncommitted or untracked changes", result.stderr)
        self.assertEqual(self.git("rev-parse", "HEAD"), before)
        self.assertEqual(self.git("status", "--porcelain"), "?? untracked.txt")

    def test_staged_changes_block_release(self):
        (self.repo / "pom.xml").write_text((self.repo / "pom.xml").read_text() + "\n")
        self.git("add", "pom.xml")
        before = self.git("rev-parse", "HEAD")
        result = self.release(check=False)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("uncommitted or untracked changes", result.stderr)
        self.assertEqual(self.git("rev-parse", "HEAD"), before)

    def test_unstaged_changes_block_release(self):
        (self.repo / "pom.xml").write_text((self.repo / "pom.xml").read_text() + "\n")
        before = self.git("rev-parse", "HEAD")
        result = self.release(check=False)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("uncommitted or untracked changes", result.stderr)
        self.assertEqual(self.git("rev-parse", "HEAD"), before)

    def test_diverged_main_blocks_before_modification(self):
        self.git("commit", "--allow-empty", "-m", "Local change")
        before = self.git("rev-parse", "HEAD")
        result = self.release(check=False)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("not synchronized", result.stderr)
        self.assertEqual(self.git("rev-parse", "HEAD"), before)
        self.assertEqual(self.git("tag", "--list"), "")

    def test_other_branch_is_rejected(self):
        self.git("switch", "-c", "feature")
        result = self.release(check=False)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("check out main", result.stderr)

    def test_failed_atomic_push_leaves_remote_unchanged(self):
        remote_before = self.git("rev-parse", "HEAD")
        self.git("tag", "2026.11.1")
        self.git("push", "origin", "refs/tags/2026.11.1")
        self.write_executable(self.remote / "hooks/pre-receive", "#!/bin/sh\nexit 1\n")
        result = self.release(check=False)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("Release commit and tag remain local", result.stderr)
        self.assertEqual(self.git("rev-parse", "2026.11.2"), self.git("rev-parse", "HEAD"))
        refs = self.git("ls-remote", "--refs", "origin")
        self.assertIn(f"{remote_before}\trefs/heads/main", refs)
        self.assertIn("refs/tags/2026.11.1", refs)
        self.assertNotIn("refs/tags/2026.11.2", refs)


if __name__ == "__main__":
    unittest.main()
