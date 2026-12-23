#!/usr/bin/env python3
"""PreToolUse 가드: 도구가 잡을 수 있는 컨벤션 위반을 막는다 (docs/plan/agent-harness.md '자동 검사').

막으면 exit 2와 stderr 메시지. 판단할 수 없으면 막지 않는다(exit 0).
"""
from __future__ import annotations

import json
import os
import re
import shlex
import subprocess
import sys

sys.dont_write_bytecode = True
from claim_issue import linked_issues  # noqa: E402

SECRET_PATTERNS = [
    re.compile(r"-----BEGIN [A-Z ]*PRIVATE KEY-----"),
    re.compile(r"AKIA[0-9A-Z]{16}"),
    re.compile(r"(?i)(secret|password|client_secret|api_key)\s*[:=]\s*['\"]?[A-Za-z0-9_\-]{12,}"),
]


def block(msg: str) -> None:
    print(f"[guard] {msg}", file=sys.stderr)
    sys.exit(2)


def git(*args: str, cwd: str) -> subprocess.CompletedProcess:
    return subprocess.run(["git", *args], cwd=cwd, capture_output=True, text=True)


def repo_root(cwd: str) -> str | None:
    r = git("rev-parse", "--show-toplevel", cwd=cwd)
    return r.stdout.strip() if r.returncode == 0 else None


def check_edit(path: str, cwd: str) -> None:
    norm = path.replace("\\", "/")
    if re.search(r"/db/migration/V[^/]*\.sql$", norm):
        root = repo_root(os.path.dirname(path) if os.path.isdir(os.path.dirname(path)) else cwd)
        if root:
            rel = os.path.relpath(path, root)
            if git("cat-file", "-e", f"origin/main:{rel}", cwd=root).returncode == 0:
                block(f"{rel}은 이미 main에 있는 마이그레이션이다. 고치지 말고 새 번호로 덧붙인다 (컨벤션 7장).")


CODE = re.compile(r'^"?(frontend|backend)/')


def check_issue(root: str, files: list[str]) -> None:
    """이슈를 잡지 않은 브랜치에서 코드를 바꾸는지. 브랜치가 없는 상태(rebase 중 등)는 보지 않는다."""
    code = next((f for f in files if CODE.match(f.replace("\\", "/"))), None)
    if not code or not NANEOZIM_REMOTE.search(git("remote", "get-url", "origin", cwd=root).stdout.strip()):
        return
    branch = git("branch", "--show-current", cwd=root).stdout.strip()
    if not branch or linked_issues(root, branch):
        return
    where = "main에서는 코드를 고치지 않는다. 작업 브랜치를 만든 뒤" if branch == "main" else f"{branch}에 연결된 이슈가 없다."
    block(f"{code}: {where} {root}에서 `python3 .claude/hooks/claim_issue.py <이슈 번호> --branch`로 이슈를 잡는다. "
          "이슈가 없으면 먼저 만든다. 번호를 모르면 사람에게 묻는다 (컨벤션 1장).")


def check_edit_issue(path: str) -> None:
    folder = os.path.dirname(path)
    while not os.path.isdir(folder) and folder != os.path.dirname(folder):
        folder = os.path.dirname(folder)
    root = repo_root(folder)
    if root:
        real = os.path.join(os.path.realpath(folder), os.path.relpath(path, folder))
        check_issue(root, [os.path.relpath(real, os.path.realpath(root))])


def commit_files(target: str, added: list[str] | None, args: list[str]) -> list[str]:
    """커밋에 들어갈 파일. 같은 명령의 앞선 git add와 commit -a는 아직 실행 전이라 작업 폴더에서 찾는다."""
    files = git("diff", "--cached", "--name-only", cwd=target).stdout.splitlines()
    if added is not None:
        out = git("status", "--porcelain", "--untracked-files=all", "--", *added, cwd=target).stdout
        files += [line[3:] for line in out.splitlines()]
    if any(a == "--all" or re.match(r"^-[a-zA-Z]*a", a) for a in args):
        files += git("diff", "--name-only", "HEAD", cwd=target).stdout.splitlines()
    return files


def is_env_file(name: str) -> bool:
    base = os.path.basename(name)
    return base == ".env" or (base.startswith(".env.") and base != ".env.example")


def git_commands(cmd: str, cwd: str) -> list[tuple[str, str, list[str]]]:
    """명령을 &&·;·|·줄바꿈으로 나눠 git 호출마다 (대상 폴더, 하위 명령, 인자)를 돌려준다.

    대상 폴더는 앞의 `cd <폴더>`와 `git -C <폴더>`를 따른다. 세션 폴더와 다른 worktree에서 일할 때 그 worktree를 본다.
    """
    found = []
    where = cwd
    for seg in re.split(r"&&|\|\||[;|\n]", cmd):
        try:
            toks = shlex.split(seg)
        except ValueError:
            toks = seg.split()
        if not toks:
            continue
        if toks[0] == "cd" and len(toks) > 1:
            where = os.path.normpath(os.path.join(where, os.path.expanduser(toks[1])))
            continue
        if toks[0] != "git":
            continue
        target, i = where, 1
        while i < len(toks) and toks[i].startswith("-"):
            if toks[i] == "-C" and i + 1 < len(toks):
                target = os.path.normpath(os.path.join(target, os.path.expanduser(toks[i + 1])))
                i += 2
            elif toks[i] == "-c" and i + 1 < len(toks):
                i += 2
            else:
                i += 1
        if i < len(toks):
            found.append((target, toks[i], toks[i + 1:]))
    return found


def push_targets_main(args: list[str], target: str) -> bool:
    """push가 main 브랜치를 바꾸는지. refspec이 없거나 HEAD면 대상 폴더의 지금 브랜치로 본다."""
    positional, skip = [], False
    for a in args:
        if skip:
            skip = False
        elif a in ("-o", "--push-option", "--repo", "--receive-pack", "--exec"):
            skip = True
        elif not a.startswith("-"):
            positional.append(a)
    current = git("branch", "--show-current", cwd=target).stdout.strip()
    refspecs = positional[1:]
    if not refspecs:
        return current == "main"
    for spec in refspecs:
        dst = spec.lstrip("+").split(":")[-1].removeprefix("refs/heads/")
        if dst == "main" or (dst == "HEAD" and current == "main"):
            return True
    return False


NANEOZIM_REMOTE = re.compile(r"[/:]haram8009/naneozim(\.git)?$")


def is_naneozim(target: str) -> bool:
    """push 대상 폴더가 naneozim 저장소인지. origin을 읽지 못하면 막는 쪽으로 본다."""
    r = git("remote", "get-url", "origin", cwd=target)
    return r.returncode != 0 or bool(NANEOZIM_REMOTE.search(r.stdout.strip()))


def check_bash(cmd: str, cwd: str) -> None:
    added: dict[str, list[str]] = {}
    for target, sub, args in git_commands(cmd, cwd):
        # main에 직접 push (문서만 바꾼 경우는 사람이 직접 한다)
        if sub == "push" and is_naneozim(target) and push_targets_main(args, target):
            block("main에 직접 push하지 않는다. 브랜치를 만들어 PR로 올린다 (컨벤션 1장).")
        # .env를 스테이징
        if sub == "add":
            for a in args:
                if is_env_file(a):
                    block(f"{a}는 커밋하지 않는다. 필요한 이름만 .env.example에 적는다 (컨벤션 9장).")
            paths = [a for a in args if not a.startswith("-")]
            # 경로 없는 add(-A, -u)는 전체다
            added.setdefault(target, []).extend(paths or [":/"])
        if sub == "commit":
            check_staged(target)
            root = repo_root(target)
            if root:
                check_issue(root, commit_files(target, added.get(target), args))


def check_staged(cwd: str) -> None:
    """커밋할 때 스테이징된 .env와 비밀."""
    for n in git("diff", "--cached", "--name-only", cwd=cwd).stdout.split():
        if is_env_file(n):
            block(f"{n}가 스테이징돼 있다. git restore --staged {n} 후 커밋한다 (컨벤션 9장).")
    diff = git("diff", "--cached", "-U0", cwd=cwd).stdout
    for line in diff.splitlines():
        if line.startswith("+") and not line.startswith("+++"):
            for p in SECRET_PATTERNS:
                if p.search(line):
                    block("스테이징된 변경에 비밀처럼 보이는 값이 있다. 환경 변수로 빼고 다시 커밋한다 (컨벤션 9장). "
                          "비밀이 아니면 사람이 직접 커밋한다.")


def main() -> None:
    try:
        data = json.load(sys.stdin)
    except Exception:
        sys.exit(0)
    tool = data.get("tool_name", "")
    inp = data.get("tool_input") or {}
    cwd = data.get("cwd") or os.getcwd()
    if tool in ("Edit", "Write", "MultiEdit", "NotebookEdit"):
        path = inp.get("file_path") or inp.get("notebook_path") or ""
        if path:
            full = os.path.abspath(os.path.join(cwd, path))
            check_edit(full, cwd)
            check_edit_issue(full)
    elif tool == "Bash":
        check_bash(inp.get("command", ""), cwd)
    sys.exit(0)


if __name__ == "__main__":
    main()
