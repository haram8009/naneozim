"""탈퇴한 시각과 계정 번호를 backend 로그에서 서버 파일로 옮긴다(#483). 쓰는 법은 infra/README.md '탈퇴한 계정 번호 남기기'

    python3 withdrawals.py [폴더]     # 기본은 ~/naneozim/.deploy, 배포 사용자로 실행한다

컨테이너를 다시 만들면 예전 로그가 함께 지워진다. release.sh가 backend를 바꾸기 전에, 그리고 매일 로그를 정리할 때 부른다.
다시 돌려도 같은 줄은 한 번만 남는다. 하나라도 옮기지 못하면 파일을 그대로 두고 실패한다.
"""

import datetime
import fcntl
import os
import re
import subprocess
import sys

PROJECT = os.environ.get("COMPOSE_PROJECT_NAME") or "naneozim"
# 로그 정리(prune.py)와 같다. 다음 실행까지 하루가 더 지나므로 29일에 지워야 30일을 넘지 않는다
KEEP_DAYS = 29
MARK = "회원 탈퇴 userId="
TIME = r"\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d+)?Z"
LOG_LINE = re.compile(rf"({TIME}) .*: {MARK}([0-9]+)")
RECORD = re.compile(rf"({TIME}) ([0-9]+)")


def docker(*args):
    result = subprocess.run(["docker", *args], capture_output=True, timeout=120)
    if result.returncode:
        # 오류에 로그 내용이 섞일 수 있어 그대로 찍지 않는다
        sys.exit(f"docker {args[0]} 실패({result.returncode})")
    return result.stdout.decode("utf-8", "replace")


def parse(text, pattern, source):
    """(시각, 번호) 목록. 모양이 다른 줄을 건너뛰면 번호를 잃은 줄 모르므로 멈춘다."""
    matches = [pattern.fullmatch(line.rstrip("\r")) for line in text.split("\n") if line]
    if None in matches:
        sys.exit(f"읽지 못한 줄이 {source}에 있다")
    return {match.groups() for match in matches}


def logged():
    # 멈춘 컨테이너도 본다. Compose 파일이 쓰다 만 상태여도 찾도록 라벨로 고른다
    containers = docker(
        "ps", "-aq",
        "--filter", f"label=com.docker.compose.project={PROJECT}",
        "--filter", "label=com.docker.compose.service=backend",
    ).split()
    records = set()
    for container in containers:
        lines = docker("logs", "--timestamps", container).split("\n")
        records |= parse("\n".join(x for x in lines if MARK in x), LOG_LINE, "backend 로그")
    return records


def main():
    folder = sys.argv[1] if len(sys.argv) > 1 else os.path.expanduser("~/naneozim/.deploy")
    if os.stat(folder).st_uid != os.geteuid():
        # root가 쓰면 배포 사용자가 다음 배포에서 읽지 못한다
        sys.exit(f"{folder}의 주인으로 실행한다")
    path = os.path.join(folder, "withdrawals.txt")
    with open(os.open(path + ".lock", os.O_CREAT | os.O_RDWR, 0o600), "w") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        records = logged()
        if os.path.exists(path):
            with open(path, encoding="utf-8") as file:
                records |= parse(file.read(), RECORD, path)
        now = datetime.datetime.now(datetime.timezone.utc)
        cutoff = (now - datetime.timedelta(days=KEEP_DAYS)).strftime("%Y-%m-%dT%H:%M:%S")
        # 새 파일을 다 쓴 뒤 바꿔 넣는다. 도중에 끊겨도 앞 기록이 남는다
        with open(os.open(path + ".next", os.O_CREAT | os.O_WRONLY | os.O_TRUNC, 0o600), "w") as file:
            file.writelines(f"{time} {user}\n" for time, user in sorted(records) if time[:19] >= cutoff)
            file.flush()
            os.fsync(file.fileno())
        os.replace(path + ".next", path)
        directory = os.open(folder, os.O_RDONLY)
        os.fsync(directory)
        os.close(directory)


if __name__ == "__main__":
    main()
