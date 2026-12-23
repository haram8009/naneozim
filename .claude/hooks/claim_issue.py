#!/usr/bin/env python3
"""이슈 잡기: 작업을 시작하기 전에 GitHub 이슈에 나를 할당한다 (docs/plan/conventions.md 1장).

  claim_issue.py 20            이슈를 잡는다. 브랜치를 만들기 전(계획 단계)에 쓴다
  claim_issue.py 20 --branch   잡고, 지금 브랜치를 그 이슈에 연결한다. 연결해야 be-guard가 코드 수정을 허용한다
  claim_issue.py 20 --take     다른 사람이나 다른 worktree가 잡은 이슈를 넘겨받는다. 사람이 확인한 뒤에만 쓴다
  claim_issue.py 20 --release  그만둔다. 할당과 연결을 푼다
  claim_issue.py 20 --branch --offline   gh를 못 쓰는 환경. 할당은 다른 도구로 먼저 하고 연결만 한다

잡지 못하면 이유를 stderr에 쓰고 exit 1.
브랜치 연결은 git config `branch.<이름>.issue`에, 브랜치를 만들기 전의 표시는 worktree의 git 폴더에 둔다.
"""
from __future__ import annotations

import argparse
import json
import os
import subprocess
import sys

PENDING = "naneozim-issue"


class ClaimError(Exception):
    pass


def git(*args: str, cwd: str) -> str:
    r = subprocess.run(["git", *args], cwd=cwd, capture_output=True, text=True, encoding="utf-8")
    return r.stdout.strip() if r.returncode == 0 else ""


def gh(*args: str) -> str:
    try:
        r = subprocess.run(["gh", *args], capture_output=True, text=True, encoding="utf-8", timeout=30)
    except FileNotFoundError:
        raise ClaimError("gh가 없다. 이슈에 할당자를 다른 도구로 등록한 뒤 --offline으로 연결한다.")
    except subprocess.TimeoutExpired:
        raise ClaimError("GitHub 응답이 없다. 잠시 뒤 다시 한다.")
    if r.returncode != 0:
        raise ClaimError(f"gh {' '.join(args[:2])} 실패: {r.stderr.strip()}")
    return r.stdout.strip()


def current_branch(cwd: str) -> str:
    return git("branch", "--show-current", cwd=cwd)


def linked_issues(cwd: str, branch: str) -> list[str]:
    return git("config", "--get-all", f"branch.{branch}.issue", cwd=cwd).split() if branch else []


def pending_path(cwd: str) -> str:
    return os.path.join(git("rev-parse", "--absolute-git-dir", cwd=cwd), PENDING)


def pending_issue(cwd: str) -> str:
    try:
        with open(pending_path(cwd), encoding="utf-8") as f:
            return f.read().strip()
    except OSError:
        return ""


def clear_pending(cwd: str, number: str) -> None:
    if pending_issue(cwd) == number:
        os.remove(pending_path(cwd))


def other_worktrees(cwd: str, number: str) -> list[str]:
    """이 이슈를 잡고 있는 다른 worktree."""
    here = os.path.realpath(git("rev-parse", "--show-toplevel", cwd=cwd))
    found = []
    for line in git("worktree", "list", "--porcelain", cwd=cwd).splitlines():
        if not line.startswith("worktree "):
            continue
        path = line[len("worktree "):]
        if not os.path.isdir(path) or os.path.realpath(path) == here:
            continue
        branch = current_branch(path)
        if number in linked_issues(path, branch) or pending_issue(path) == number:
            found.append(f"{path} [{branch or '브랜치 없음'}]")
    return found


def assignees(number: str) -> list[str]:
    issue = json.loads(gh("issue", "view", number, "--json", "state,assignees"))
    if issue["state"] != "OPEN":
        raise ClaimError(f"#{number}는 닫힌 이슈다.")
    return [a["login"] for a in issue["assignees"]]


def assign(number: str, take: bool) -> None:
    me = gh("api", "user", "--jq", ".login")
    before = assignees(number)
    others = [a for a in before if a != me]
    if me not in before:
        if others and not take:
            raise ClaimError(f"#{number}는 {', '.join(others)}가 하고 있다. 다른 이슈를 고르거나, 상대와 정한 뒤 --take로 넘겨받는다.")
        gh("issue", "edit", number, "--add-assignee", me)
        if not take:
            # 둘이 동시에 잡았으면 둘 다 물러난다. 한쪽만 물러나게 할 순서가 없다.
            late = [a for a in assignees(number) if a != me]
            if late:
                gh("issue", "edit", number, "--remove-assignee", me)
                raise ClaimError(f"#{number}를 {', '.join(late)}와 동시에 잡아 내 할당을 풀었다. 누가 할지 정하고 다시 한다.")
    if take and others:
        gh("issue", "edit", number, "--remove-assignee", ",".join(others))


def claim(number: str, cwd: str, branch: bool = False, take: bool = False, offline: bool = False) -> str:
    name = current_branch(cwd)
    if branch and name in ("", "main"):
        raise ClaimError("작업 브랜치에서 --branch를 쓴다. 먼저 git switch -c <종류>/<설명> origin/main.")
    held = other_worktrees(cwd, number)
    if held and not take:
        raise ClaimError(f"#{number}는 내 다른 worktree가 잡고 있다: {', '.join(held)}. 거기서 이어서 하거나, 사람이 확인한 뒤 --take를 쓴다.")
    if not offline:
        assign(number, take)
    if not branch:
        with open(pending_path(cwd), "w", encoding="utf-8") as f:
            f.write(number + "\n")
        return f"#{number}를 잡았다. 브랜치를 만든 뒤 --branch로 다시 실행해 연결한다."
    if number not in linked_issues(cwd, name):
        git("config", "--add", f"branch.{name}.issue", number, cwd=cwd)
    clear_pending(cwd, number)
    return f"#{number}를 잡고 {name}에 연결했다."


def release(number: str, cwd: str, offline: bool = False) -> str:
    if not offline:
        gh("issue", "edit", number, "--remove-assignee", gh("api", "user", "--jq", ".login"))
    clear_pending(cwd, number)
    name = current_branch(cwd)
    if number in linked_issues(cwd, name):
        git("config", "--unset-all", f"branch.{name}.issue", f"^{number}$", cwd=cwd)
    return f"#{number}를 놓았다."


def main() -> int:
    for stream in (sys.stdout, sys.stderr):
        stream.reconfigure(encoding="utf-8")
    p = argparse.ArgumentParser(description="GitHub 이슈에 나를 할당하고 브랜치를 연결한다")
    p.add_argument("issue", help="이슈 번호. 예: 20, #20")
    p.add_argument("--branch", action="store_true", help="지금 브랜치를 이슈에 연결한다")
    p.add_argument("--take", action="store_true", help="잡혀 있는 이슈를 넘겨받는다")
    p.add_argument("--release", action="store_true", help="할당과 연결을 푼다")
    p.add_argument("--offline", action="store_true", help="GitHub를 부르지 않는다")
    a = p.parse_args()
    number = a.issue.lstrip("#")
    if not number.isdigit():
        p.error("이슈 번호는 숫자다")
    try:
        if a.release:
            print(release(number, os.getcwd(), a.offline))
        else:
            print(claim(number, os.getcwd(), a.branch, a.take, a.offline))
    except ClaimError as e:
        print(f"[claim] {e}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
