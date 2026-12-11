"""be-guard.py 테스트. 실행: python3 -m unittest discover -s .claude/hooks -p 'test_*.py'"""
from __future__ import annotations

import json
import os
import subprocess
import sys
import tempfile
import unittest

HOOK = os.path.join(os.path.dirname(os.path.abspath(__file__)), "be-guard.py")


def sh(*args: str, cwd: str) -> None:
    subprocess.run(args, cwd=cwd, check=True, capture_output=True)


class PushTest(unittest.TestCase):
    """세션 폴더(cwd)는 main 브랜치이고, 작업 브랜치는 다른 worktree에 있다."""

    @classmethod
    def setUpClass(cls) -> None:
        cls.tmp = tempfile.TemporaryDirectory()
        cls.main = os.path.join(cls.tmp.name, "main")
        cls.feat = os.path.join(cls.tmp.name, "feat")
        os.makedirs(cls.main)
        sh("git", "init", "-q", "-b", "main", cwd=cls.main)
        sh("git", "-c", "user.name=t", "-c", "user.email=t@t", "commit", "-q", "--allow-empty", "-m", "init", cwd=cls.main)
        sh("git", "worktree", "add", "-q", "-b", "feat/x", cls.feat, cwd=cls.main)

    @classmethod
    def tearDownClass(cls) -> None:
        cls.tmp.cleanup()

    def run_hook(self, command: str, cwd: str | None = None) -> int:
        data = {"tool_name": "Bash", "tool_input": {"command": command}, "cwd": cwd or self.main}
        return subprocess.run(
            [sys.executable, HOOK], input=json.dumps(data), capture_output=True, text=True
        ).returncode

    def test_세션_폴더가_main이면_push를_막는다(self) -> None:
        self.assertEqual(self.run_hook("git push -u origin"), 2)

    def test_main으로_가는_refspec은_막는다(self) -> None:
        for cmd in ("git push origin main", "git push origin HEAD:main", "git push origin +main",
                    "git push origin feat/x:refs/heads/main"):
            with self.subTest(cmd=cmd):
                self.assertEqual(self.run_hook(cmd, cwd=self.feat), 2)

    def test_cd로_옮긴_worktree의_브랜치를_본다(self) -> None:
        self.assertEqual(self.run_hook(f"cd {self.feat} && git push -u origin feat/x"), 0)
        self.assertEqual(self.run_hook(f"cd {self.feat}\ngit push -u origin"), 0)
        self.assertEqual(self.run_hook(f"cd {self.main} && git push -u origin", cwd=self.feat), 2)

    def test_git_C로_가리킨_worktree의_브랜치를_본다(self) -> None:
        self.assertEqual(self.run_hook(f"git -C {self.feat} push -u origin feat/x"), 0)
        self.assertEqual(self.run_hook(f"git -C {self.main} push", cwd=self.feat), 2)

    def test_push가_아닌_명령의_main은_보지_않는다(self) -> None:
        cmd = "git push -u origin feat/x && gh pr create --base main --title t"
        self.assertEqual(self.run_hook(cmd, cwd=self.feat), 0)

    def test_env를_스테이징하면_막는다(self) -> None:
        self.assertEqual(self.run_hook("git add .env"), 2)
        self.assertEqual(self.run_hook(f"git -C {self.feat} add backend/.env.local"), 2)
        self.assertEqual(self.run_hook("git add .env.example README.md"), 0)

    def test_다른_worktree의_스테이징된_env를_커밋하면_막는다(self) -> None:
        env = os.path.join(self.feat, ".env")
        with open(env, "w") as f:
            f.write("A=1\n")
        sh("git", "add", "-f", ".env", cwd=self.feat)
        try:
            self.assertEqual(self.run_hook(f"git -C {self.feat} commit -m x"), 2)
            self.assertEqual(self.run_hook(f"cd {self.feat} && git commit -m x"), 2)
        finally:
            sh("git", "rm", "-q", "--cached", ".env", cwd=self.feat)
            os.remove(env)


if __name__ == "__main__":
    unittest.main()
