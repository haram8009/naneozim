#!/usr/bin/env python3
"""main의 마이그레이션이 바뀌면, 마이그레이션을 바꾼 열린 PR의 CI Required를 다시 돌린다 (#642).

.github/workflows/migration-recheck.yml이 main의 코드로 부른다. actions: write 토큰을 쓰므로
PR의 코드는 받지 않고, PR에서 온 값은 번호·커밋 SHA·파일 이름 비교에만 쓴다.
CI Required만 다시 돌려 앞 작업의 결과를 그대로 쓴다. 다시 도는 동안은 그 검사가 대기 상태다.
초안과 fork의 PR도 다시 돌린다. 초안을 풀 때는 CI가 새로 돌지 않아 예전 성공이 남기 때문이다.
"""

from __future__ import annotations

import json
import os
import subprocess
import sys
import time
from typing import Callable

from migration_order import DIRECTORY

REQUIRED, CHECK = "CI Required", "Migration order"  # ci-required.yml의 작업 이름
Get = Callable[[str], list]


def changes_migration(get: Get, number: int) -> bool:
    files = [file for page in get(f"pulls/{number}/files?per_page=100") for file in as_list(page)]
    names = [name for file in files for name in (file["filename"], file.get("previous_filename", ""))]
    return any(name.startswith(f"{DIRECTORY}/") for name in names)


def as_list(page: object) -> list:
    return page if isinstance(page, list) else [page]


def settle(get: Get, rerun: Callable[[int], None], number: int) -> str:
    """이 PR에 할 일을 끝냈으면 한 일을, 기다렸다 다시 봐야 하면 빈 문자열을 준다."""
    pull = get(f"pulls/{number}")[0]
    if pull["state"] != "open":
        return "닫혔다"
    runs = [
        run
        for page in get(
            f"actions/workflows/ci-required.yml/runs?head_sha={pull['head']['sha']}&event=pull_request&per_page=100"
        )
        for run in page["workflow_runs"]
    ]
    if not runs:
        return "CI가 돈 적이 없어 이미 막혀 있다"
    run = max(runs, key=lambda run: run["id"])  # 필수 검사는 가장 새 실행의 결과를 본다
    jobs = {
        job["name"]: job
        for page in get(f"actions/runs/{run['id']}/jobs?per_page=100")
        for job in page["jobs"]
    }
    required = jobs.get(REQUIRED)
    if required is None or required["status"] not in ("in_progress", "completed"):
        return "CI Required가 아직 시작하지 않아 스스로 새 main과 비교한다"
    if required["status"] != "completed" or run["status"] != "completed":
        return ""  # 새 main을 받기 전에 비교했을 수 있다. 끝나야 다시 돌릴 수 있다
    if required["conclusion"] != "success":
        return "이미 실패해 막혀 있다"
    # ci-required.yml이 main과 비교해 고른 결과를 쓴다. PR의 파일 목록은 다른 PR 위에 쌓은 PR에서 앞 PR의 것이 빠진다
    if CHECK in jobs and jobs[CHECK]["conclusion"] == "skipped":
        return "마이그레이션을 바꾸지 않았다"
    if CHECK not in jobs:
        if not changes_migration(get, number):
            return "마이그레이션을 바꾸지 않았다"
        raise LookupError("번호 비교가 없던 때의 CI라 다시 돌려도 보지 않는다. 최신 main을 합쳐 push한다")
    if get(f"pulls/{number}")[0]["head"]["sha"] != pull["head"]["sha"]:
        return ""  # 옛 실행을 다시 돌리면 concurrency가 새 push의 CI를 취소한다
    rerun(required["id"])
    return "CI Required를 다시 돌린다"


def recheck(get: Get, rerun: Callable[[int], None], wait: Callable[[], None], rounds: int) -> list[str]:
    """다시 돌리지 못한 PR과 이유를 준다."""
    # base가 main이 아닌 PR도 본다. 앞 PR이 머지되면 base가 main으로 바뀐다
    pulls = [pull["number"] for page in get("pulls?state=open&per_page=100") for pull in as_list(page)]
    waiting = {number: "CI Required가 끝나지 않았다" for number in pulls}
    failed = []
    for turn in range(rounds):
        if turn:
            wait()
        for number in list(waiting):
            try:
                done = settle(get, rerun, number)
            except LookupError as error:
                failed.append(f"#{number}: {error}")
                del waiting[number]
                continue
            except subprocess.CalledProcessError:
                waiting[number] = "GitHub가 요청을 거절했다. 30일이 지난 CI면 새로 push한다"
                continue
            if done:
                print(f"#{number}: {done}")
                del waiting[number]
        if not waiting:
            break
    return failed + [f"#{number}: {why}" for number, why in waiting.items()]


def main() -> int:
    repo = os.environ["GITHUB_REPOSITORY"]

    def get(path: str) -> list:
        command = ["gh", "api", "--paginate", "--slurp", f"repos/{repo}/{path}"]
        return json.loads(subprocess.run(command, check=True, stdout=subprocess.PIPE, encoding="utf-8").stdout)

    def rerun(job: int) -> None:
        command = ["gh", "api", "--method", "POST", "--silent", f"repos/{repo}/actions/jobs/{job}/rerun"]
        subprocess.run(command, check=True)

    failed = recheck(get, rerun, lambda: time.sleep(10), rounds=30)
    for line in failed:
        print(f"::error::예전 성공으로 머지될 수 있는 PR {line}")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
