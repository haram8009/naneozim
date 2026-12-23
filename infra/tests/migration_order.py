#!/usr/bin/env python3
"""PR의 Flyway 마이그레이션이 지금 main 뒤에 순서대로 붙는지 본다 (#642).

CI는 빈 DB에 처음부터 적용하므로, 운영에 적용된 번호보다 낮은 번호가 들어와도 통과한다(#631).
실행할 때마다 origin의 main을 새로 받아 비교한다. PR을 만들 때의 base와 비교하지 않는다.
쓰는 법: python3 infra/tests/migration_order.py [PR 커밋]   (기본값 HEAD. 커밋한 내용만 본다)
"""

from __future__ import annotations

import re
import subprocess
import sys

DIRECTORY = "backend/src/main/resources/db/migration"
EXCEPTIONS = "infra/tests/migration-exceptions.txt"
MAIN = "refs/remotes/origin/main"
NAME = re.compile(r"V(\d+(?:[._]\d+)*)__[\w.-]+\.sql", re.ASCII)
EXCEPTION = re.compile(r"(\S+)\s+#\d+\s+\S.*")


def git(*args: str) -> str:
    return subprocess.run(["git", *args], check=True, stdout=subprocess.PIPE, encoding="utf-8").stdout


def version(path: str) -> tuple[int, ...] | None:
    """Flyway처럼 점과 밑줄로 나눈 수를 차례로 비교한다. 없는 자리는 0이라 26과 26_0은 같다."""
    match = NAME.fullmatch(path.rsplit("/", 1)[-1])
    if match is None:
        return None
    parts = [int(part) for part in re.split(r"[._]", match[1])]
    while parts and parts[-1] == 0:
        parts.pop()
    return tuple(parts)


def migrations(commit: str) -> dict[str, str]:
    """마이그레이션 폴더 아래의 경로 → 모드와 blob. Flyway처럼 하위 폴더도 본다."""
    entries = git("ls-tree", "-r", "-z", "--full-tree", commit, "--", f"{DIRECTORY}/").split("\0")
    split = (entry.split("\t", 1) for entry in entries if entry)
    return {path.removeprefix(f"{DIRECTORY}/"): meta for meta, path in split}


def exception_lines(commit: str) -> set[str]:
    if not git("ls-tree", "--full-tree", commit, "--", EXCEPTIONS):
        return set()
    lines = (line.strip() for line in git("show", f"{commit}:{EXCEPTIONS}").splitlines())
    return {line for line in lines if not line.startswith("#")}


def renamed(path: str, major: int) -> str:
    folder, slash, name = path.rpartition("/")
    return f"{folder}{slash}V{major}__{name.split('__', 1)[1]}"


def check(head: str) -> tuple[list[str], list[str]]:
    """(막을 이유, 통과시킨 예외)를 준다."""
    base = git("merge-base", MAIN, head).strip()
    old, new, main = migrations(base), migrations(head), migrations(MAIN)
    # 이 PR이 처음 더한 줄만 통한다. main에 들어간 줄은 기록이다
    allowed = {
        match[1]: line
        for line in exception_lines(head) - exception_lines(base) - exception_lines(MAIN)
        if (match := EXCEPTION.fullmatch(line))
    }
    errors, notes, added = [], [], []
    for path in sorted(old.keys() | new.keys()):
        if new.get(path) in (old.get(path), main.get(path)):
            continue  # 이 PR이 바꾸지 않았거나, 바꾼 결과가 이미 main과 같다
        if path not in main or path not in old:
            added.append(path)
        elif path in allowed:
            notes.append(allowed[path])
        else:
            what = "고쳤다" if path in new else "지웠거나 이름을 바꿨다"
            errors.append(
                f"{path}: main에 있는 마이그레이션을 {what}. 되돌리고 새 번호의 파일로 덧붙인다. "
                f"꼭 필요하면 {EXCEPTIONS}에 한 줄을 더한다"
            )

    for path in [path for path in added if version(path) is None]:
        added.remove(path)
        errors.append(f"{path}: 이름에서 번호를 읽을 수 없다. V<번호>__<설명>.sql로 바꾼다")
    if not added:
        return errors, notes

    numbered = {path: number for path in main if (number := version(path)) is not None}
    top = max(numbered, key=lambda path: numbered[path], default="")
    last = numbered.get(top, ())
    taken = {number: path for path, number in numbered.items()}
    for path in sorted(added, key=lambda path: (version(path), path)):
        number = version(path)
        if number > last:
            last = number
        else:
            why = f"{taken[number]}와 번호가 겹친다" if number in taken else "앞 번호보다 커야 한다"
            last = (last[0] + 1,)
            errors.append(f"{path} → {renamed(path, last[0])}: 이름을 바꾼다. {why}. 지금 main의 마지막은 {top}이다")
        taken.setdefault(number, path)
    return errors, notes


def annotate(level: str, message: str) -> None:
    # 파일 이름의 줄바꿈으로 다른 Actions 명령을 끼워 넣지 못하게 한다
    message = message.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")
    print(f"::{level}::{message}")


def main() -> int:
    git("fetch", "--quiet", "--no-tags", "origin", f"+refs/heads/main:{MAIN}")
    errors, notes = check(sys.argv[1] if len(sys.argv) > 1 else "HEAD")
    for note in notes:
        annotate("warning", f"마이그레이션 예외: {note}")
    for error in errors:
        annotate("error", error)
    print(f"main {git('rev-parse', '--short', MAIN).strip()} 기준: {'실패' if errors else '통과'}")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sys.exit(main())
