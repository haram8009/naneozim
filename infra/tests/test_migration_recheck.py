"""migration_recheck.py 테스트. GitHub는 부르지 않는다."""

from __future__ import annotations

import subprocess
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
import migration_recheck as mr  # noqa: E402

MIGRATION = {"filename": f"{mr.DIRECTORY}/V28__a.sql"}
CHANGES = ("Detect core changes", "completed", "success")
CHECKED = [CHANGES, ("Migration order", "completed", "success")]
SKIPPED = [CHANGES, ("Migration order", "completed", "skipped")]


class FakeGitHub:
    """PR 번호 → 파일, 실행 목록. 실행은 (id, 상태, 작업들)이고, 여러 번 물으면 다음 모습으로 넘어간다."""

    def __init__(self, pulls: dict[int, dict]) -> None:
        self.pulls, self.reruns, self.refuse, self.waited, self.asked = pulls, [], 0, 0, 0

    def get(self, path: str) -> list[dict]:
        parts = path.split("?")[0].split("/")
        if path.startswith("pulls?"):
            return [{"number": n} for n in self.pulls]
        if parts[0] == "pulls" and parts[-1] == "files":
            return self.pulls[int(parts[1])]["files"]
        if parts[0] == "pulls":
            n = int(parts[1])
            self.asked += 1
            sha = "f" * 40 if self.asked == self.pulls[n].get("pushed_at") else f"{n:040d}"
            return [{"state": self.pulls[n].get("state", "open"), "head": {"sha": sha}}]
        if path.startswith("actions/workflows/ci-required.yml/runs?"):
            n = int(path.split("head_sha=")[1].split("&")[0])
            return [{"workflow_runs": [{"id": i, "status": s} for i, s, _ in self.view(n)]}]
        run = int(parts[2])
        jobs = next(j for n in self.pulls for i, _, j in self.view(n) if i == run)
        return [{"jobs": [
            {"id": run * 10 + k, "name": name, "status": status, "conclusion": conclusion}
            for k, (name, status, conclusion) in enumerate(jobs)
        ]}]

    def view(self, number: int) -> list:
        views = self.pulls[number].get("views", [[]])
        return views[min(self.waited, len(views) - 1)]

    def rerun(self, job: int) -> None:
        if self.refuse:
            self.refuse -= 1
            raise subprocess.CalledProcessError(1, "gh")
        self.reruns.append(job)

    def wait(self) -> None:
        self.waited += 1


def pull(*views: list, files: list | None = None, **extra: object) -> dict:
    return {"files": files or [MIGRATION], "views": list(views), **extra}


def run(number: int, status: str, required: tuple[str, str | None] | None, jobs: list = CHECKED) -> tuple:
    return number, status, jobs + ([("CI Required", *required)] if required else [])


DONE = ("completed", "success")


class RecheckTest(unittest.TestCase):
    def recheck(self, pulls: dict[int, dict], refuse: int = 0) -> tuple[list[int], list[str]]:
        hub = FakeGitHub(pulls)
        hub.refuse = refuse
        failed = mr.recheck(hub.get, hub.rerun, hub.wait, rounds=5)
        return hub.reruns, failed

    def test_통과한_PR은_CI_Required만_다시_돌린다(self) -> None:
        self.assertEqual(self.recheck({7: pull([run(1, "completed", DONE)])}), ([12], []))

    def test_번호_비교를_건너뛴_PR은_마이그레이션이_없으니_건드리지_않는다(self) -> None:
        self.assertEqual(self.recheck({7: pull([run(1, "completed", DONE, jobs=SKIPPED)])}), ([], []))

    def test_PR의_base_기준_파일이_아니라_main과_비교한_CI로_고른다(self) -> None:
        """다른 PR 위에 쌓은 PR은 자기 파일 목록에 앞 PR의 마이그레이션이 없다."""
        stacked = pull([run(1, "completed", DONE)], files=[{"filename": "README.md"}])
        self.assertEqual(self.recheck({7: stacked}), ([12], []))

    def test_다시_돌리기_직전에_새_push가_오면_옛_실행으로_새_CI를_밀어내지_않는다(self) -> None:
        views = [run(1, "completed", DONE)], [run(1, "completed", DONE), run(2, "in_progress", None)]
        self.assertEqual(self.recheck({7: pull(*views, pushed_at=2)}), ([], []))

    def test_실행이_여러_개면_가장_새_실행만_다시_돌린다(self) -> None:
        self.assertEqual(self.recheck({7: pull([run(1, "completed", DONE), run(3, "completed", DONE)])}), ([32], []))

    def test_아직_CI_Required를_시작하지_않은_실행은_스스로_새_main을_보므로_둔다(self) -> None:
        for required in (None, ("queued", None)):
            with self.subTest(required):
                self.assertEqual(self.recheck({7: pull([run(1, "in_progress", required)])}), ([], []))

    def test_CI_Required가_도는_중이면_끝난_뒤_다시_돌린다(self) -> None:
        views = [run(1, "in_progress", ("in_progress", None))], [run(1, "in_progress", DONE)], [run(1, "completed", DONE)]
        self.assertEqual(self.recheck({7: pull(*views)}), ([12], []))

    def test_실패했거나_CI가_돈_적이_없는_PR은_이미_막혀_있어_둔다(self) -> None:
        failed = pull([run(1, "completed", ("completed", "failure"))])
        self.assertEqual(self.recheck({7: failed, 8: pull([])}), ([], []))

    def test_그사이_닫힌_PR은_둔다(self) -> None:
        self.assertEqual(self.recheck({7: pull([run(1, "completed", DONE)], state="closed")}), ([], []))

    def test_이_검사가_없던_때의_실행은_다시_돌려도_소용없어_실패로_알린다(self) -> None:
        reruns, failed = self.recheck({7: pull([run(1, "completed", DONE, jobs=CHECKED[:1])])})
        self.assertEqual(reruns, [])
        self.assertIn("#7", failed[0])

    def test_이_검사가_없던_때의_실행도_마이그레이션이_없으면_둔다(self) -> None:
        old = run(1, "completed", DONE, jobs=CHECKED[:1])
        self.assertEqual(self.recheck({7: pull([old], files=[{"filename": "README.md"}])}), ([], []))
        moved = [{"filename": "x.sql", "previous_filename": MIGRATION["filename"]}]
        self.assertEqual(len(self.recheck({7: pull([old], files=moved)})[1]), 1)

    def test_GitHub가_잠깐_거절하면_다시_시도한다(self) -> None:
        self.assertEqual(self.recheck({7: pull([run(1, "completed", DONE)])}, refuse=2), ([12], []))

    def test_끝내_다시_돌리지_못한_PR은_실패로_알리고_다른_PR은_계속한다(self) -> None:
        stuck = pull([run(1, "in_progress", ("in_progress", None))])
        reruns, failed = self.recheck({7: stuck, 8: pull([run(2, "completed", DONE)])})
        self.assertEqual(reruns, [22])
        self.assertEqual(len(failed), 1)
        self.assertIn("#7", failed[0])


if __name__ == "__main__":
    unittest.main()
