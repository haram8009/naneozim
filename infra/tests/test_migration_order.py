"""migration_order.py 테스트. 임시 git 저장소로 원격 main과 PR 브랜치를 만든다. DB와 네트워크는 쓰지 않는다."""

from __future__ import annotations

import os
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).with_name("migration_order.py")
sys.path.insert(0, str(SCRIPT.parent))
import migration_order as mo  # noqa: E402

V26 = ["V26__favorite_key.sql", "V26_0_1__feedback_approval.sql", "V26_1__feedback_discord.sql"]
V27 = "V27__item_condition.sql"


class MigrationOrderTest(unittest.TestCase):
    """origin은 원격, work는 PR 작성자의 저장소다. 처음 main에는 V26_1까지 있다."""

    env = {
        **os.environ, "GIT_CONFIG_GLOBAL": os.devnull, "GIT_CONFIG_NOSYSTEM": "1",
        "GIT_AUTHOR_NAME": "t", "GIT_AUTHOR_EMAIL": "t@example.com",
        "GIT_COMMITTER_NAME": "t", "GIT_COMMITTER_EMAIL": "t@example.com",
    }

    @classmethod
    def setUpClass(cls) -> None:
        """한 번만 만들고 테스트마다 복사한다. 원격 주소는 상대 경로라 복사해도 맞는다."""
        tmp = tempfile.TemporaryDirectory()
        cls.addClassCleanup(tmp.cleanup)
        cls.template = Path(tmp.name)
        origin, work = cls.template / "origin.git", cls.template / "work"
        subprocess.run(["git", "init", "-q", "--bare", "-b", "main", str(origin)], check=True, env=cls.env)
        subprocess.run(["git", "init", "-q", "-b", "main", str(work)], check=True, env=cls.env)
        first = cls()
        first.origin, first.work = origin, work
        first.git("remote", "add", "origin", "../origin.git")
        first.main_push({name: f"-- {name}" for name in V26})
        first.git("switch", "-q", "-c", "pr")

    def setUp(self) -> None:
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        shutil.copytree(self.template, tmp.name, dirs_exist_ok=True)
        self.origin, self.work = Path(tmp.name, "origin.git"), Path(tmp.name, "work")

    def git(self, *args: str) -> str:
        return subprocess.run(
            ["git", *args], cwd=self.work, check=True, env=self.env, capture_output=True, text=True
        ).stdout.strip()

    def commit(self, files: dict[str, str | None], *, exceptions: str | None = None) -> None:
        for name, body in files.items():
            path = self.work / mo.DIRECTORY / name
            if body is None:
                path.unlink()
            else:
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(body, encoding="utf-8")
        if exceptions is not None:
            path = self.work / mo.EXCEPTIONS
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(exceptions, encoding="utf-8")
        self.git("add", "-A")
        self.git("commit", "-q", "--allow-empty", "-m", "c")

    def main_push(self, files: dict[str, str | None], *, exceptions: str | None = None) -> None:
        """다른 PR이 main에 들어온다. PR 브랜치와 이 저장소의 origin/main은 그대로 둔다."""
        here = self.git("branch", "--show-current")
        if here != "main":
            self.git("switch", "-q", "main")
        self.commit(files, exceptions=exceptions)
        self.git("push", "-q", str(self.origin), "main")
        if here != "main":
            self.git("switch", "-q", here)

    def check(self) -> tuple[int, str]:
        run = subprocess.run(
            [sys.executable, str(SCRIPT), self.git("rev-parse", "HEAD")],
            cwd=self.work, env=self.env, capture_output=True, text=True,
        )
        return run.returncode, run.stdout + run.stderr

    def assert_passes(self) -> str:
        code, out = self.check()
        self.assertEqual(code, 0, out)
        return out

    def assert_fails(self, *words: str) -> str:
        code, out = self.check()
        self.assertEqual(code, 1, out)
        for word in words:
            self.assertIn(word, out)
        return out

    def test_613처럼_통과한_뒤_main에_V27이_들어오면_같은_커밋이_실패한다(self) -> None:
        self.commit({"V26_2__feedback_erasure.sql": "x"})
        self.assert_passes()
        self.main_push({V27: "y"})
        self.assert_fails("V26_2__feedback_erasure.sql → V28__feedback_erasure.sql", V27)

    def test_main에_V27이_있으면_V28은_통과한다(self) -> None:
        self.main_push({V27: "y"})
        self.commit({"V28__feedback_erasure.sql": "x"})
        self.assert_passes()

    def test_main에_이미_있는_번호와_겹치면_이름이_달라도_실패한다(self) -> None:
        self.main_push({V27: "y"})
        self.commit({"V27__other.sql": "x"})
        self.assert_fails("V27__other.sql → V28__other.sql", "겹친다")

    def test_두_PR이_같은_이름을_더하면_나중_PR이_실패한다(self) -> None:
        self.main_push({V27: "y"})
        self.commit({V27: "x"})
        self.assert_fails(f"{V27} → V28__item_condition.sql")

    def test_PR_안에서_번호가_겹치면_실패한다(self) -> None:
        self.commit({"V27__a.sql": "x", "V27_0__b.sql": "y"})
        self.assert_fails("겹친다", "→ V28__")

    def test_여러_개를_더하면_PR_안의_순서를_지켜_번호를_알린다(self) -> None:
        self.main_push({V27: "y"})
        self.commit({"V26_2__a.sql": "x", "V28__b.sql": "y", "V30__c.sql": "z"})
        out = self.assert_fails("V26_2__a.sql → V28__a.sql", "V28__b.sql → V29__b.sql")
        self.assertNotIn("V30__c.sql →", out)

    def test_main의_파일을_고치면_실패한다(self) -> None:
        self.commit({V26[2]: "changed"})
        self.assert_fails(V26[2], "고쳤다")

    def test_main의_파일을_지우면_실패한다(self) -> None:
        self.commit({V26[2]: None})
        self.assert_fails(V26[2], "지웠거나")

    def test_main의_파일_이름을_바꾸면_새_번호가_커도_실패한다(self) -> None:
        self.commit({V26[2]: None, "V28__feedback_discord.sql": f"-- {V26[2]}"})
        self.assert_fails(V26[2], "지웠거나", mo.EXCEPTIONS)

    def test_예외를_적은_이름_변경은_통과하고_그_사실을_알린다(self) -> None:
        self.commit(
            {V26[2]: None, "V28__feedback_discord.sql": f"-- {V26[2]}"},
            exceptions=f"# 설명\n{V26[2]} #631 운영에 적용된 적이 없다\n",
        )
        self.assertIn("#631 운영에 적용된 적이 없다", self.assert_passes())

    def test_예외는_적은_파일에만_통한다(self) -> None:
        self.commit({V26[1]: "changed", V26[2]: "changed"}, exceptions=f"{V26[2]} #631 이유\n")
        self.assertNotIn(f"{V26[2]}: ", self.assert_fails(V26[1]))

    def test_이슈_번호와_이유가_없는_예외는_통하지_않는다(self) -> None:
        for line in (V26[2], f"{V26[2]} #631", f"{V26[2]} 이유만"):
            with self.subTest(line):
                self.commit({V26[2]: "changed"}, exceptions=line + "\n")
                self.assert_fails(V26[2])

    def test_main에_이미_있는_예외는_다시_쓸_수_없다(self) -> None:
        self.main_push({}, exceptions=f"{V26[2]} #631 이유\n")
        self.git("merge", "-q", "main")
        self.commit({V26[2]: "changed"})
        self.assert_fails(V26[2])

    def test_예외로도_낮은_번호는_통과하지_않는다(self) -> None:
        self.main_push({V27: "y"})
        self.commit({"V26_2__a.sql": "x"}, exceptions="V26_2__a.sql #631 이유\n")
        self.assert_fails("V26_2__a.sql → V28__a.sql")

    def test_마이그레이션이_없는_PR은_통과한다(self) -> None:
        self.main_push({V27: "y"})
        (self.work / "README.md").write_text("x", encoding="utf-8")
        self.commit({})
        self.assert_passes()

    def test_PR을_딴_뒤_main이_고치거나_지운_파일은_탓하지_않는다(self) -> None:
        self.main_push({V26[1]: "changed", V26[2]: None, V27: "y"})
        self.commit({"V28__a.sql": "x"})
        self.assert_passes()

    def test_main에_똑같이_들어간_파일은_다시_보지_않는다(self) -> None:
        self.main_push({V27: "y", "V28__later.sql": "z"})
        self.commit({V27: "y", "V29__a.sql": "x"})
        self.assert_passes()

    def test_번호를_읽을_수_없는_이름은_실패한다(self) -> None:
        for name in ("v27__a.sql", "V27_a.sql", "V27__a.SQL", "R__a.sql", "V__a.sql", "V27__a b;c.sql"):
            with self.subTest(name):
                self.commit({name: "x"})
                self.assert_fails("이름")
                self.commit({name: None})

    def test_하위_폴더의_파일도_본다(self) -> None:
        self.commit({"sub/V26_0_2__a.sql": "x"})
        self.assert_fails("sub/V26_0_2__a.sql → sub/V27__a.sql")

    def test_origin에서_main을_받지_못하면_옛_값으로_통과시키지_않는다(self) -> None:
        self.commit({V27: "x"})
        self.assert_passes()
        self.git("remote", "set-url", "origin", "../none.git")
        self.assertNotEqual(self.check()[0], 0)

    def test_파일_이름으로_Actions_명령을_끼워_넣지_못한다(self) -> None:
        self.commit({"a\n::notice::x.sql": "x"})
        self.assertNotIn("\n::notice::", self.assert_fails("이름"))


class VersionTest(unittest.TestCase):
    def test_점과_밑줄을_Flyway처럼_비교한다(self) -> None:
        names = ["V26_10__x.sql", "V27__x.sql", "V26_1__x.sql", "V9__x.sql", "V26__x.sql", "V26.2__x.sql", "V26_0_1__x.sql"]
        self.assertEqual(
            sorted(names, key=mo.version),
            ["V9__x.sql", "V26__x.sql", "V26_0_1__x.sql", "V26_1__x.sql", "V26.2__x.sql", "V26_10__x.sql", "V27__x.sql"],
        )

    def test_뒤에_붙은_0과_앞에_붙은_0은_같은_번호다(self) -> None:
        self.assertEqual(mo.version("V26__x.sql"), mo.version("V26_0__x.sql"))
        self.assertEqual(mo.version("V26_1__x.sql"), mo.version("V026.01__x.sql"))


if __name__ == "__main__":
    unittest.main()
