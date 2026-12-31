#!/usr/bin/env python3
"""release-tag-guard 判定测试（python3 scripts/test_release_tag_guard.py）。"""
import importlib.util
import re
import subprocess
import sys
import unittest
from pathlib import Path

SCRIPTS_DIR = Path(__file__).resolve().parent
ROOT = SCRIPTS_DIR.parent
GUARD = SCRIPTS_DIR / "release-tag-guard.py"
RELEASE_YML = ROOT / ".github" / "workflows" / "release.yml"

_spec = importlib.util.spec_from_file_location("release_tag_guard", GUARD)
guard = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(guard)

SKIP_TAGS = [
    "0.6.0-rc.1", "v0.6.0-rc.1",
    "0.6.0-rc.2", "v0.6.0-rc.2",
    "1.0.0-SNAPSHOT", "v1.0.0-SNAPSHOT",
    "0.6.0-alpha.1", "v0.6.0-alpha.1",
    "0.6.0-beta.1", "v0.6.0-beta.1",
    "0.6.0-M1", "v0.6.0-M1",
    # 边界：缺序号 / 未知后缀一律 fail-closed 跳过
    "0.6.0-rc", "v0.6.0-rc",
    "0.6.0-jdk15on", "v0.6.0-jdk15on",
    "0.6.0-foo", "v0.6.0-foo",
]

PUBLISH_TAGS = [
    "0.6.0", "v0.6.0",
    "0.6.0-jdk15on.1", "v0.6.0-jdk15on.1",
    "0.3.0", "v0.3.0",
]


class TestDecision(unittest.TestCase):
    def test_skip_tags(self):
        for tag in SKIP_TAGS:
            with self.subTest(tag=tag):
                self.assertFalse(guard.is_publishable(tag))

    def test_publish_tags(self):
        for tag in PUBLISH_TAGS:
            with self.subTest(tag=tag):
                self.assertTrue(guard.is_publishable(tag))


class TestCli(unittest.TestCase):
    def _run(self, *args):
        return subprocess.run(
            [sys.executable, str(GUARD), *args],
            capture_output=True, text=True,
        )

    def test_publish_exit_zero(self):
        for tag in PUBLISH_TAGS:
            with self.subTest(tag=tag):
                r = self._run(tag)
                self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
                self.assertTrue(r.stdout.startswith(f"publish\t{tag}\t"), r.stdout)

    def test_skip_exit_one(self):
        for tag in SKIP_TAGS:
            with self.subTest(tag=tag):
                r = self._run(tag)
                self.assertEqual(r.returncode, 1, r.stdout + r.stderr)
                self.assertTrue(r.stdout.startswith(f"skip\t{tag}\t"), r.stdout)

    def test_missing_or_malformed_arg_exit_two(self):
        for args in ([], [""], [" v0.6.0"]):
            with self.subTest(args=args):
                self.assertEqual(self._run(*args).returncode, 2)


class TestReleaseWorkflowWiring(unittest.TestCase):
    def test_guard_gates_release_job(self):
        text = RELEASE_YML.read_text(encoding="utf-8")
        self.assertRegex(text, r"(?m)^  guard:\n")
        self.assertRegex(text, r"python3 scripts/release-tag-guard\.py \"\$GITHUB_REF_NAME\"")
        self.assertRegex(text, r"(?m)^\s+publish: \$\{\{ steps\.\S+\.outputs\.publish \}\}$")
        self.assertRegex(text, r"(?m)^  release:\n(?:.*\n)*?\s+needs: guard\n")
        self.assertRegex(text, r"(?m)^\s+if: needs\.guard\.outputs\.publish == 'true'$")
        # deploy 命令保留在 release job 内（被 if 守住）
        self.assertIn("mvn -B -ntp -P release -DskipTests deploy", text)
        # tag 触发条件保持 v*（预发布 tag 由 guard 判定跳过）
        self.assertRegex(text, r"(?ms)^on:\n\s+push:\n\s+tags:\n\s+- 'v\*'$")

    def test_deploy_only_in_release_job(self):
        text = RELEASE_YML.read_text(encoding="utf-8")
        guard_block = re.search(r"(?ms)^  guard:\n(.*?)^  release:\n", text).group(1)
        self.assertNotIn("deploy", guard_block)


if __name__ == "__main__":
    unittest.main()
