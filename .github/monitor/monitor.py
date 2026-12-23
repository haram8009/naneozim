"""External production checks. Only incident names and timestamps enter the cache."""
import http.client
import json
import os
from pathlib import Path
import socket
import ssl
import subprocess
import sys
import tempfile
import time
from datetime import datetime, timedelta, timezone
from urllib.request import Request, urlopen

HOST = "naneozim.duckdns.org"
HEALTH = "/api/actuator/health"
STATE = Path("monitor-state.json")
KST = timezone(timedelta(hours=9))
DISK = "OCI 디스크 여유 공간"
BACKUP = "PostgreSQL 백업"
BACKUP_UNIT = "naneozim-postgres-backup.service"
CERT = "TLS 인증서 만료 임박"
DAY = 86400


def timestamp(seconds):
    return datetime.fromtimestamp(seconds, KST).strftime("%Y-%m-%d %H:%M:%S KST")


def http_problem(path):
    conn = http.client.HTTPSConnection(HOST, timeout=6)
    try:
        conn.request("GET", path)
        response = conn.getresponse()
        if response.status != 200:
            return f"HTTP {response.status}"
        if path == HEALTH:
            data = json.loads(response.read(65536))
            if not isinstance(data, dict) or data.get("status") != "UP":
                return "API 상태가 UP이 아님"
    finally:
        conn.close()
    return None


def check_http(path):
    for attempt in range(3):
        try:
            error = http_problem(path)
        except (OSError, http.client.HTTPException, ValueError) as exc:
            error = type(exc).__name__
        if not error:
            return None
        if attempt < 2:
            time.sleep(5)
    return error


def expiry():
    context = ssl.create_default_context()
    with socket.create_connection((HOST, 443), timeout=8) as raw:
        with context.wrap_socket(raw, server_hostname=HOST) as tls:
            return ssl.cert_time_to_seconds(tls.getpeercert()["notAfter"])


def read_host(command):
    # Only callers' fixed commands are used. Do not forward the webhook to SSH.
    with tempfile.TemporaryDirectory() as folder:
        key = Path(folder) / "key"
        hosts = Path(folder) / "known_hosts"
        key.write_text(os.environ["DEPLOY_SSH_KEY"].strip() + "\n")
        key.chmod(0o600)
        hosts.write_text(os.environ["DEPLOY_KNOWN_HOSTS"].strip() + "\n")
        result = subprocess.run(
            ["ssh", "-F", "/dev/null", "-i", str(key), "-o", "BatchMode=yes",
             "-o", "IdentitiesOnly=yes", "-o", "StrictHostKeyChecking=yes",
             "-o", f"UserKnownHostsFile={hosts}", "-o", "ConnectTimeout=10",
             "--", os.environ["TARGET"], command],
            capture_output=True, text=True, timeout=25, check=True,
            env={"PATH": os.environ["PATH"]},
        )
    return result.stdout


def disk_free():
    output = read_host("LC_ALL=C df -l -t ext4 -t xfs -t btrfs --output=size,avail")
    rows = [map(int, line.split()) for line in output.splitlines()[1:]]
    return min(100 * free / size for size, free in rows if size > 0)


def backup_checks():
    # The oneshot service fails on pg_dump, an empty archive, or an OCI upload error.
    # Read only systemd fields, never journal output or the service environment.
    output = read_host(
        "systemctl show --no-pager --all "
        "--property=LoadState,ActiveState,Result,ExecMainExitTimestampMonotonic,ExecMainStatus "
        + BACKUP_UNIT
    )
    fields = dict(line.split("=", 1) for line in output.splitlines())
    if fields["LoadState"] != "loaded":
        raise ValueError()
    checks = {BACKUP + " 조회": None}
    active = fields["ActiveState"]
    if active == "failed" or (active == "inactive" and fields["Result"] != "success"):
        checks[BACKUP] = f"덤프 생성·업로드 작업 실패. {BACKUP_UNIT} 실행 기록을 확인하세요."
    elif (active == "inactive" and int(fields["ExecMainExitTimestampMonotonic"]) > 0
          and fields["ExecMainStatus"] == "0"):
        checks[BACKUP] = None
    # Starting a retry or rebooting the host is not evidence of recovery.
    return checks


def measurements():
    checks = {f"HTTPS {path}": check_http(path) for path in ("/", HEALTH)}
    try:
        expires = expiry()
        checks["TLS 인증서 조회"] = None
    except (OSError, ValueError, KeyError) as exc:
        expires = None
        checks["TLS 인증서 조회"] = type(exc).__name__
    try:
        free = disk_free()
        checks["OCI 디스크 조회"] = None
    except (OSError, subprocess.SubprocessError, ValueError, KeyError) as exc:
        free = None
        checks["OCI 디스크 조회"] = type(exc).__name__
    try:
        checks.update(backup_checks())
    except (OSError, subprocess.SubprocessError, ValueError, KeyError) as exc:
        checks[BACKUP + " 조회"] = type(exc).__name__
    return checks, expires, free


def evaluate(previous, now, checks, expires, free):
    # An unavailable measurement cannot clear a previously reported incident.
    state = previous.copy()
    events = []
    checks = checks.copy()
    if expires is not None:
        left = expires - now
        checks[CERT] = (f"만료 {timestamp(expires)} · 잔여 {left / DAY:.2f}일"
                        if left <= 14 * DAY else None)
    if free is not None:
        checks[DISK] = f"여유 {free:.2f}% (기준 10% 미만)" if free < 10 else None
    for name, error in checks.items():
        if error:
            incident = state.setdefault(name, {"since": now, "sent": False})
            if name == DISK and now - incident["since"] < 600:
                continue
            if not incident["sent"]:
                events.append(f"🔴 {name} · {error}\n최초 감지 {timestamp(incident['since'])}")
                state[name] = {**incident, "sent": True}
        elif name in state:
            if state.pop(name)["sent"]:
                events.append(f"🟢 {name} 복구")
    return state, events


def notify(events, now, test=False):
    label = "모의 시험" if test else "운영"
    message = f"**[{label}] {HOST}** · {timestamp(now)}\n" + "\n".join(events)
    payload = {"username": "naneozim 운영", "content": message,
               "allowed_mentions": {"parse": []}}
    try:
        req = Request(os.environ["WEBHOOK"], data=json.dumps(payload).encode(),
                      headers={"Content-Type": "application/json", "User-Agent": "naneozim-monitor"})
        with urlopen(req, timeout=10) as response:
            if response.status not in (200, 204):
                raise ValueError()
    except (OSError, ValueError, http.client.HTTPException, KeyError):
        raise SystemExit("Discord 전송 실패. 웹훅과 채널 권한을 확인하세요.") from None


def run():
    if not os.environ.get("WEBHOOK"):
        raise SystemExit("DISCORD_DEPLOY_WEBHOOK_URL이 필요합니다.")
    if sys.argv[1:] == ["--test-discord"]:
        now = int(time.time())
        state, events = evaluate({}, now, {"HTTPS /": "HTTP 503", BACKUP: "덤프 생성 실패"}, now + DAY, 5)
        state, delayed = evaluate(state, now + 600, {}, None, 5)
        notify(events + delayed, now, test=True)
        _, restored = evaluate(state, now + 601, {"HTTPS /": None, BACKUP: None}, now + 90 * DAY, 50)
        notify(restored, now, test=True)
        return

    previous = json.loads(STATE.read_text()) if STATE.exists() else {}
    checks, expires, free = measurements()
    now = int(time.time())
    state, events = evaluate(previous, now, checks, expires, free)
    print(timestamp(now), checks, "만료", timestamp(expires) if expires else "미확인",
          "최소 여유(%)", free, "감지 중", list(state))
    if events:
        notify(events, now)
    if state != previous:
        STATE.write_text(json.dumps(state))
        with open(os.environ["GITHUB_OUTPUT"], "a") as output:
            print("changed=true", file=output)


if __name__ == "__main__":
    run()
