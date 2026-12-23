"""claim_issue.py와 be-guard의 이슈 검사 테스트. GitHub는 부르지 않는다."""
from __future__ import annotations

import json
import os
import subprocess
import sys
import tempfile
import unittest
from unittest import mock

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import claim_issue as ci  # noqa: E402


def sh(*args: str, cwd: str) -> None:
    subprocess.run(args, cwd=cwd, check=True, capture_output=True)


class FakeGh:
    def __init__(self, assigned: list[str] | None = None, state: str = "OPEN", rival: str = "") -> None:
        self.assigned, self.state, self.rival = list(assigned or []), state, rival

    def __call__(self, *args: str) -> str:
        if args[0] == "api":
            return "me"
        if args[1] == "view":
            return json.dumps({"state": self.state, "assignees": [{"login": a} for a in self.assigned]})
        if args[3] == "--add-assignee":
            self.assigned += [args[4]] + ([self.rival] if self.rival else [])
        else:
            self.assigned = [a for a in self.assigned if a not in args[4].split(",")]
        return ""


class Base(unittest.TestCase):
    def setUp(self) -> None:
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.main = os.path.join(tmp.name, "main")
        self.feat = os.path.join(tmp.name, "feat")
        os.makedirs(self.main)
        sh("git", "init", "-q", "-b", "main", cwd=self.main)
        sh("git", "config", "user.name", "t", cwd=self.main)
        sh("git", "config", "user.email", "t@t", cwd=self.main)
        sh("git", "remote", "add", "origin", "https://github.com/haram8009/naneozim.git", cwd=self.main)
        sh("git", "commit", "-q", "--allow-empty", "-m", "init", cwd=self.main)
        sh("git", "worktree", "add", "-q", "-b", "feat/x", self.feat, cwd=self.main)

    def use(self, gh: FakeGh) -> FakeGh:
        p = mock.patch.object(ci, "gh", gh)
        p.start()
        self.addCleanup(p.stop)
        return gh


class ClaimTest(Base):
    def test_할당자가_없으면_나를_등록하고_브랜치를_연결한다(self) -> None:
        gh = self.use(FakeGh())
        ci.claim("20", self.feat)
        self.assertEqual(ci.pending_issue(self.feat), "20")
        ci.claim("20", self.feat, branch=True)
        self.assertEqual(gh.assigned, ["me"])
        self.assertEqual(ci.linked_issues(self.feat, "feat/x"), ["20"])
        self.assertEqual(ci.pending_issue(self.feat), "")

    def test_다른_사람이_잡았으면_멈추고_take면_넘겨받는다(self) -> None:
        gh = self.use(FakeGh(["you"]))
        with self.assertRaisesRegex(ci.ClaimError, "you"):
            ci.claim("20", self.feat, branch=True)
        self.assertEqual((gh.assigned, ci.linked_issues(self.feat, "feat/x")), (["you"], []))
        ci.claim("20", self.feat, branch=True, take=True)
        self.assertEqual(gh.assigned, ["me"])

    def test_같이_할당된_이슈는_그대로_잡는다(self) -> None:
        gh = self.use(FakeGh(["you", "me"]))
        ci.claim("20", self.feat)
        self.assertEqual(gh.assigned, ["you", "me"])

    def test_동시에_잡으면_내_할당을_풀고_멈춘다(self) -> None:
        gh = self.use(FakeGh(rival="you"))
        with self.assertRaisesRegex(ci.ClaimError, "동시에"):
            ci.claim("20", self.feat)
        self.assertEqual(gh.assigned, ["you"])

    def test_닫힌_이슈는_잡지_않는다(self) -> None:
        self.use(FakeGh(state="CLOSED"))
        with self.assertRaisesRegex(ci.ClaimError, "닫힌"):
            ci.claim("20", self.feat)

    def test_내_다른_worktree가_잡았으면_계획_중이어도_멈춘다(self) -> None:
        self.use(FakeGh())
        for branch in (False, True):
            with self.subTest(branch=branch):
                ci.claim("20", self.feat, branch=branch)
                with self.assertRaisesRegex(ci.ClaimError, "feat/x"):
                    ci.claim("20", self.main)

    def test_main에는_연결하지_않는다(self) -> None:
        self.use(FakeGh())
        with self.assertRaises(ci.ClaimError):
            ci.claim("20", self.main, branch=True)

    def test_놓으면_할당과_연결이_풀린다(self) -> None:
        gh = self.use(FakeGh())
        ci.claim("20", self.feat, branch=True)
        ci.claim("21", self.feat, branch=True)
        ci.release("20", self.feat)
        self.assertEqual(gh.assigned, [])
        self.assertEqual(ci.linked_issues(self.feat, "feat/x"), ["21"])


class GuardTest(Base):
    def hook(self, tool: str, cwd: str | None = None, **inp: str) -> int:
        data = {"tool_name": tool, "tool_input": inp, "cwd": cwd or self.main}
        return subprocess.run([sys.executable, os.path.join(HERE, "be-guard.py")],
                              input=json.dumps(data), capture_output=True, text=True).returncode

    def edit(self, root: str, path: str) -> int:
        return self.hook("Write", file_path=os.path.join(root, path), content="x")

    def link(self) -> None:
        sh("git", "config", "--add", "branch.feat/x.issue", "20", cwd=self.feat)

    def test_연결하지_않은_브랜치는_코드만_막는다(self) -> None:
        self.assertEqual(self.edit(self.feat, "frontend/src/new/A.vue"), 2)
        self.assertEqual(self.edit(self.feat, "backend/A.java"), 2)
        self.assertEqual(self.edit(self.main, "backend/A.java"), 2)
        self.assertEqual(self.edit(self.feat, "docs/a.md"), 0)

    def test_연결하면_다른_worktree의_세션에서도_고칠_수_있다(self) -> None:
        self.link()
        self.assertEqual(self.edit(self.feat, "frontend/src/new/A.vue"), 0)

    def test_브랜치가_없는_상태와_다른_저장소는_막지_않는다(self) -> None:
        sh("git", "checkout", "-q", "--detach", cwd=self.feat)
        self.assertEqual(self.edit(self.feat, "backend/A.java"), 0)
        sh("git", "remote", "set-url", "origin", "https://github.com/a/b.git", cwd=self.main)
        self.assertEqual(self.edit(self.main, "backend/A.java"), 0)

    def test_셸로_고친_코드는_커밋에서_막는다(self) -> None:
        for name in ("backend/A.java", "docs/a.md"):
            path = os.path.join(self.feat, name)
            os.makedirs(os.path.dirname(path))
            with open(path, "w") as f:
                f.write("x\n")
        at = f"cd {self.feat} && "
        self.assertEqual(self.hook("Bash", command=at + "git add -A && git commit -m x"), 2)
        self.assertEqual(self.hook("Bash", command=at + "git add docs && git commit -m x"), 0)
        sh("git", "add", "backend", cwd=self.feat)
        self.assertEqual(self.hook("Bash", command=at + "git commit -m x"), 2)
        self.link()
        self.assertEqual(self.hook("Bash", command=at + "git add -A && git commit -m x"), 0)
        sh("git", "commit", "-q", "-m", "x", cwd=self.feat)
        sh("git", "config", "--unset-all", "branch.feat/x.issue", cwd=self.feat)
        with open(os.path.join(self.feat, "backend/A.java"), "w") as f:
            f.write("y\n")
        self.assertEqual(self.hook("Bash", command=at + "git commit -am x"), 2)


if __name__ == "__main__":
    unittest.main()
