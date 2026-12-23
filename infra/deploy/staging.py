"""Validate rendered Compose projects before starting or stopping staging."""
import argparse
import fcntl
import http.client
import json
import os
from pathlib import Path
import re
import subprocess
import sys
from urllib.parse import urlsplit

PROJECT = "naneozim-staging"
FEEDBACK = {"SHEETS_ID", "FEEDBACK_DISCORD_ENABLED", "FEEDBACK_DISCORD_WEBHOOK_URL"}
ALLOWED = {"POSTHOG_KEY", "PUBLIC_ORIGIN", "KAKAO_CLIENT_ID", "KAKAO_CLIENT_SECRET",
           "KAKAO_ADMIN_KEY", "DB_PASSWORD", "BACKEND_IMAGE", "FRONTEND_IMAGE",
           "OPENAI_API_KEY", "OPENAI_BASE_URL"} | FEEDBACK
AI_HOSTS = {"https://api.openai.com/v1", "https://gms.ssafy.io/gmsapi/api.openai.com/v1"}


def require(condition, field):
    if not condition:
        raise SystemExit(f"Staging isolation check failed ({field})")


def webhook(url):
    match = re.fullmatch(r"https://discord[.]com/api/webhooks/([1-9][0-9]*)/([A-Za-z0-9._-]+)", url)
    require(match and match[2] not in (".", ".."), "feedback webhook")
    return match.groups()


def channel(hook):
    # 서로 다른 웹후크도 같은 채널에 글을 쓸 수 있다. 메시지는 보내지 않는다.
    connection = http.client.HTTPSConnection("discord.com", timeout=5)
    try:
        connection.request("GET", f"/api/v10/webhooks/{hook[0]}/{hook[1]}",
                           headers={"User-Agent": "DiscordBot (https://github.com/haram8009/naneozim, 1.0)"})
        response = connection.getresponse()
        require(response.status == 200, "feedback webhook lookup")
        data = json.loads(response.read(65536))
        require(isinstance(data, dict) and data.get("id") == hook[0]
                and isinstance(data.get("channel_id"), str)
                and re.fullmatch("[1-9][0-9]*", data["channel_id"]), "feedback channel")
        return data["channel_id"]
    except (OSError, http.client.HTTPException, ValueError):
        raise SystemExit("Staging isolation check failed (feedback webhook lookup)") from None
    finally:
        connection.close()


def validate_feedback(api, other):
    sheet = api.get("SHEETS_ID")
    if sheet:
        require(re.fullmatch("[A-Za-z0-9_-]+", sheet)
                and "SHEETS_ID" in other and sheet != other["SHEETS_ID"], "feedback sheet")
    enabled = api.get("FEEDBACK_DISCORD_ENABLED", "false")
    url = api.get("FEEDBACK_DISCORD_WEBHOOK_URL")
    require(enabled in ("true", "false") and (enabled == "false" or url), "feedback enabled")
    if not url:
        return
    target = webhook(url)
    require("FEEDBACK_DISCORD_WEBHOOK_URL" in other, "production feedback configuration")
    live_url = other["FEEDBACK_DISCORD_WEBHOOK_URL"]
    live = webhook(live_url) if live_url else None
    require(not live or live[0] != target[0], "feedback webhook")
    destination = channel(target)
    require(not live or destination != channel(live), "feedback channel")


def compose(directory, staging, *args, capture=False):
    # Neither shell exports nor automatic override discovery may choose the target.
    env = {"PATH": os.environ["PATH"], "HOME": os.environ["HOME"]}
    command = ["docker", "compose", "--env-file", ".env.staging" if staging else ".env",
               "-f", "docker-compose.yml"]
    if staging:
        env["NGINX_PORT"] = "8001"
        command += ["-p", PROJECT, "-f", "docker-compose.staging.yml"]
    elif (directory / "docker-compose.override.yml").exists():
        command += ["-f", "docker-compose.override.yml"]
    return subprocess.run(command + list(args), cwd=directory, env=env, check=True,
                          stdout=subprocess.PIPE if capture else None,
                          stderr=subprocess.PIPE if capture else None).stdout


def render(directory, staging):
    return json.loads(compose(directory, staging, "config", "--format", "json", capture=True))


def start_validated(directory, rendered):
    # 웹후크 조회 후 파일을 다시 읽으면 검사하지 않은 전송 대상이 적용될 수 있다.
    # 검증한 설정은 표준 입력으로만 넘기고, 이미 해석한 값의 재치환을 막는다.
    manifest = json.dumps(rendered).replace("$", "$$").encode()
    env = {"PATH": os.environ["PATH"], "HOME": os.environ["HOME"], "COMPOSE_DISABLE_ENV_FILE": "1"}
    for args in (["--wait", "--wait-timeout", "180", "--pull", "always", "db", "backend", "frontend"],
                 ["--no-deps", "--force-recreate", "nginx"]):
        subprocess.run(["docker", "compose", "-p", PROJECT, "-f", "-", "up", "-d", *args],
                       input=manifest, cwd=directory, env=env, check=True)


def validate(prod, stage, directory):
    live = prod["services"]
    test = stage["services"]
    require(prod["name"] != stage["name"] == PROJECT, "project")
    for kind, key in (("volumes", "db-data"), ("volumes", "access-log"), ("networks", "default")):
        resource = stage[kind][key]
        require(not resource.get("external") and not resource.get("driver_opts")
                and resource["name"] == f"{PROJECT}_{key}"
                and all(item["name"] != resource["name"] for item in prod[kind].values()), kind)
    require(set(test) == {"db", "backend", "frontend", "nginx"}, "services")
    for name, service in test.items():
        require(set(service["networks"]) == {"default"} and not service.get("network_mode")
                and not service.get("volumes_from") and not service.get("links")
                and not service.get("external_links"), "service connections")
        if name != "nginx":
            require(not service.get("ports"), "published port")
        if name not in ("db", "nginx"):
            require(not service.get("volumes"), "application mounts")
    records = [m for m in test["nginx"]["volumes"] if m["type"] == "volume"]
    require(len(records) == 1 and records[0]["source"] == "access-log"
            and records[0]["target"] == "/var/log/naneozim", "access log mount")
    binds = [m for m in test["nginx"]["volumes"] if m["type"] != "volume"]
    expected = {str(directory / "docs"): "/usr/share/nginx/docs",
                str(directory / "nginx/default.conf"): "/etc/nginx/conf.d/default.conf"}
    require(len(binds) == 2 and all(m["type"] == "bind" and m.get("read_only")
            and expected.get(m["source"]) == m["target"]
            and str(Path(m["source"]).resolve()) == m["source"] for m in binds), "nginx mounts")
    mounts = test["db"]["volumes"]
    require(len(mounts) == 1 and mounts[0]["type"] == "volume"
            and mounts[0]["source"] == "db-data"
            and mounts[0]["target"] == "/var/lib/postgresql/data", "DB mount")
    ports = test["nginx"]["ports"]
    require(len(ports) == 1 and ports[0]["host_ip"] == "127.0.0.1"
            and ports[0]["target"] == 80 and str(ports[0]["published"]) == "8001"
            and all(str(p["published"]) != "8001" for s in live.values()
                    for p in s.get("ports", [])), "port")

    key = test["frontend"]["environment"].get("POSTHOG_KEY")
    if key:
        require(re.fullmatch(r"phc_[A-Za-z0-9]+", key)
                and key != live["frontend"].get("environment", {}).get("POSTHOG_KEY"),
                "analytics project")
    db = test["db"]["environment"]
    api = test["backend"]["environment"]
    other = live["backend"]["environment"]
    require(db["POSTGRES_DB"] == db["POSTGRES_USER"] == api["DB_USERNAME"] == "naneozim_staging"
            and db["POSTGRES_USER"] != live["db"]["environment"]["POSTGRES_USER"]
            and api["DB_URL"] == "jdbc:postgresql://db:5432/naneozim_staging"
            and db["POSTGRES_PASSWORD"] == api["DB_PASSWORD"]
            and db["POSTGRES_PASSWORD"] != live["db"]["environment"]["POSTGRES_PASSWORD"], "DB")
    origin = api["PUBLIC_ORIGIN"]
    require(re.fullmatch(r"https://(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\.)+[a-z]{2,}", origin)
            and urlsplit(origin).hostname != (urlsplit(other["PUBLIC_ORIGIN"]).hostname or "").rstrip("."),
            "HTTPS origin")
    require(api["KAKAO_REDIRECT_URI"] == origin + "/api/auth/kakao/callback"
            and api["KAKAO_REDIRECT_URI"] != other["KAKAO_REDIRECT_URI"]
            and api["KAKAO_CLIENT_ID"] != other["KAKAO_CLIENT_ID"]
            and (not api["KAKAO_CLIENT_SECRET"]
                 or api["KAKAO_CLIENT_SECRET"] != other["KAKAO_CLIENT_SECRET"])
            # 운영 Compose가 이 이름을 받기 전 버전일 수 있어 없으면 빈 값으로 본다
            and (not api.get("KAKAO_ADMIN_KEY")
                 or api["KAKAO_ADMIN_KEY"] != other.get("KAKAO_ADMIN_KEY")), "Kakao")
    require((not api["OPENAI_API_KEY"] or api["OPENAI_API_KEY"] != other.get("OPENAI_API_KEY"))
            and api["OPENAI_BASE_URL"] in AI_HOSTS, "AI")
    tags = set()
    for service in ("backend", "frontend"):
        image = test[service]["image"]
        require(re.fullmatch(f"ghcr.io/haram8009/naneozim-{service}:staging-[0-9a-f]{{40}}", image)
                and image != live[service]["image"], service)
        tags.add(image.split(":")[-1])
    require(len(tags) == 1, "image revision")
    validate_feedback(api, other)


def check_ownership(stage):
    env = {"PATH": os.environ["PATH"], "HOME": os.environ["HOME"]}
    owners = subprocess.check_output([
        "docker", "ps", "-a", "--filter", f"label=com.docker.compose.project={PROJECT}",
        "--format", '{{.Label "com.docker.compose.project.working_dir"}}',
    ], cwd=stage, env=env, text=True)
    require(all(owner == str(stage) for owner in owners.splitlines()), "project ownership")
    return bool(owners)


def shutdown(stage):
    if not check_ownership(stage):
        return
    env = {"PATH": os.environ["PATH"], "HOME": os.environ["HOME"]}
    # No files from the deployment, no external resources and no volume deletion.
    manifest = {"services": {name: {"image": "busybox"}
                             for name in ("backend", "frontend", "nginx", "db")}}
    subprocess.run(["docker", "compose", "--env-file", "/dev/null", "-p", PROJECT,
                    "-f", "-", "down"], input=json.dumps(manifest), text=True, check=True,
                   cwd=stage, env=env)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("action", choices=["check", "up", "down"])
    parser.add_argument("production", type=Path)
    parser.add_argument("staging", type=Path)
    args = parser.parse_args()
    prod, stage = args.production.resolve(), args.staging.resolve()
    require(prod != stage and not (stage / ".env").exists(), "staging directory")
    if args.action == "check":
        return launch(args.action, prod, stage)
    # The Compose project is shared across all checkouts of the deployment user.
    with (Path.home() / f".{PROJECT}.lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        if args.action == "down":
            shutdown(stage)
            return
        launch(args.action, prod, stage)


def launch(action, prod, stage):
    config = stage / ".env.staging"
    require(not config.is_symlink()
            and not config.samefile(prod / ".env"), "environment files")
    with config.open() as source:
        seen = set()
        for line in source:
            if not line.strip() or line.lstrip().startswith("#"):
                continue
            key, _, value = line.rstrip("\n").partition("=")
            require(key in ALLOWED - seen and re.fullmatch(r"[A-Za-z0-9_./:+@=-]*", value),
                    "environment keys or format")
            seen.add(key)
    rendered = render(stage, True)
    require((seen & FEEDBACK) <= rendered["services"]["backend"]["environment"].keys(),
            "feedback configuration")
    validate(render(prod, False), rendered, stage)
    print("Staging isolation verified.", flush=True)
    if action == "up":
        check_ownership(stage)
        start_validated(stage, rendered)
        health = subprocess.check_output([
            "curl", "-q", "--noproxy", "*", "--fail", "--silent", "--retry", "5",
            # nginx가 막 뜬 때는 거절이 아니라 연결이 끊긴다(curl 52·56)
            "--retry-all-errors", "--max-time", "5", "http://127.0.0.1:8001/api/actuator/health",
        ], cwd=stage)
        require(json.loads(health)["status"] == "UP", "local nginx health")


if __name__ == "__main__":
    try:
        main()
    except (KeyError, ValueError, OSError, subprocess.CalledProcessError):
        sys.exit("Staging command failed. Check files, permissions and Docker Compose.")
