#!/usr/bin/env python3
"""PreToolUse 가드: 도구가 잡을 수 있는 컨벤션 위반을 막는다 (docs/plan/agent-harness.md '자동 검사').

막으면 exit 2와 stderr 메시지. 판단할 수 없으면 막지 않는다(exit 0).
"""
from __future__ import annotations

import json
import os
import re
import subprocess
import sys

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
    if "/backend/build/" in norm:
        block("생성 코드(backend/build/**)는 고치지 않는다. backend/openapi.yaml을 고치고 다시 빌드한다 (컨벤션 5장).")
    if re.search(r"/db/migration/V[^/]*\.sql$", norm):
        root = repo_root(os.path.dirname(path) if os.path.isdir(os.path.dirname(path)) else cwd)
        if root:
            rel = os.path.relpath(path, root)
            if git("cat-file", "-e", f"origin/main:{rel}", cwd=root).returncode == 0:
                block(f"{rel}은 이미 main에 있는 마이그레이션이다. 고치지 말고 새 번호로 덧붙인다 (컨벤션 7장).")


def is_env_file(name: str) -> bool:
    base = os.path.basename(name)
    return base == ".env" or (base.startswith(".env.") and base != ".env.example")


def check_bash(cmd: str, cwd: str) -> None:
    # main에 직접 push (문서만 바꾼 경우는 사람이 직접 한다)
    if re.search(r"\bgit\s+push\b", cmd):
        if re.search(r"(\s|:)main(\s|$)", cmd):
            block("main에 직접 push하지 않는다. 브랜치를 만들어 PR로 올린다 (컨벤션 1장).")
        if git("branch", "--show-current", cwd=cwd).stdout.strip() == "main":
            block("지금 브랜치가 main이다. 브랜치를 만들어 PR로 올린다 (컨벤션 1장).")

    # .env를 스테이징
    if re.search(r"\bgit\s+add\b", cmd):
        for tok in cmd.split():
            if is_env_file(tok):
                block(f"{tok}는 커밋하지 않는다. 필요한 이름만 .env.example에 적는다 (컨벤션 9장).")

    # 커밋할 때 스테이징된 비밀
    if re.search(r"\bgit\s+commit\b", cmd):
        names = git("diff", "--cached", "--name-only", cwd=cwd).stdout.split()
        for n in names:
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
            check_edit(os.path.abspath(os.path.join(cwd, path)), cwd)
    elif tool == "Bash":
        check_bash(inp.get("command", ""), cwd)
    sys.exit(0)


if __name__ == "__main__":
    main()
