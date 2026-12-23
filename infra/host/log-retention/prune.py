"""나너짐 컨테이너의 30일 지난 로그와 3개월 지난 접속 기록을 지운다(#395·#501). root로 하루에 한 번 돈다.

Docker의 json-file은 용량으로만 회전해서, 기록이 적으면 오래된 줄이 계속 남는다. 같은 서버의 다른 프로젝트는 건드리지 않는다.
"""

import datetime
import glob
import json
import os
import subprocess

PROJECTS = ("naneozim", "naneozim-staging")
# 다음 실행까지 하루가 더 지나므로 29일에 지워야 30일을 넘지 않는다
KEEP_DAYS = 29
# IP와 접속 시각은 3개월을 채운다(통신비밀보호법 시행령 제41조 제2항 제2호). 가장 긴 석 달이 92일이다
ACCESS_KEEP_DAYS = 92


def docker(*args):
    return subprocess.run(
        ["docker", *args], check=True, capture_output=True, text=True
    ).stdout.split()


def docker_time(line):
    return json.loads(line)["time"]


def access_time(line):
    # Nginx 컨테이너도 UTC로 적는다
    time = line.split(b" ", 1)[0].decode()
    datetime.datetime.fromisoformat(time)
    return time


def days_ago(days):
    now = datetime.datetime.now(datetime.timezone.utc)
    return (now - datetime.timedelta(days=days)).strftime("%Y-%m-%dT%H:%M:%S")


def kept_offset(file, cutoff, time_of):
    """남길 첫 줄의 위치. 줄은 시간순이고, 읽지 못하는 줄은 앞줄과 같이 다룬다."""
    offset = 0
    for line in file:
        try:
            # 둘 다 UTC다. 소수점 아래 길이가 달라 초까지만 견준다
            if time_of(line)[:19] >= cutoff:
                return offset
        except (ValueError, KeyError, TypeError):
            pass
        offset += len(line)
    return offset


def prune(path, cutoff, time_of=docker_time):
    # Docker와 Nginx가 이 파일을 O_APPEND로 열어 두고 쓴다. 파일을 바꾸면 새 로그를 잃으므로 같은 파일을 비우고 남길 줄을 다시 쓴다
    with open(path, "rb") as source, open(path, "ab") as target:
        offset = kept_offset(source, cutoff, time_of)
        if offset == 0:
            return False
        source.seek(offset)
        kept = source.read()
        # 비우기 직전까지 새로 적힌 줄을 마저 읽는다
        while more := source.read():
            kept += more
        target.truncate(0)
        target.write(kept)
    return True


def main():
    cutoff = days_ago(KEEP_DAYS)
    access_cutoff = days_ago(ACCESS_KEEP_DAYS)
    changed = 0
    for project in PROJECTS:
        ids = docker("ps", "-aq", "--filter", f"label=com.docker.compose.project={project}")
        for container in ids:
            for log in docker("inspect", "--format", "{{.LogPath}}", container):
                for path in [log, *glob.glob(glob.escape(log) + ".[0-9]*")]:
                    if not os.path.exists(path):
                        continue
                    changed += prune(path, cutoff)
                    # 회전이 끝나 비어 있는 파일은 지운다. 지금 쓰는 파일은 남긴다
                    if path != log and os.path.getsize(path) == 0:
                        os.unlink(path)
        volumes = docker(
            "volume", "ls", "-q",
            "--filter", f"label=com.docker.compose.project={project}",
            "--filter", "label=com.docker.compose.volume=access-log",
        )
        for volume in volumes:
            for folder in docker("volume", "inspect", "--format", "{{.Mountpoint}}", volume):
                path = os.path.join(folder, "access.log")
                if os.path.exists(path):
                    changed += prune(path, access_cutoff, access_time)
    print(f"pruned log files: {changed}")


if __name__ == "__main__":
    main()
