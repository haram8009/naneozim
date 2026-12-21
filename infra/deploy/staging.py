"""Validate rendered Compose projects before starting or stopping staging."""
import argparse
import fcntl
import json
import os
from pathlib import Path
import re
import subprocess
import sys
from urllib.parse import urlsplit

PROJECT = "naneozim-staging"
ALLOWED = {"PUBLIC_ORIGIN", "KAKAO_CLIENT_ID", "KAKAO_CLIENT_SECRET",
           "DB_PASSWORD", "BACKEND_IMAGE", "FRONTEND_IMAGE"}


def require(condition, field):
    if not condition:
        raise SystemExit(f"Staging isolation check failed ({field})")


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


def validate(prod, stage):
    live = prod["services"]
    test = stage["services"]
    require(prod["name"] != stage["name"] == PROJECT, "project")
    for kind, key in (("volumes", "db-data"), ("networks", "default")):
        resource = stage[kind][key]
        require(not resource.get("external") and resource["name"] == f"{PROJECT}_{key}"
                and all(item["name"] != resource["name"] for item in prod[kind].values()), kind)
    mounts = test["db"]["volumes"]
    require(len(mounts) == 1 and mounts[0]["type"] == "volume"
            and mounts[0]["source"] == "db-data"
            and mounts[0]["target"] == "/var/lib/postgresql/data", "DB mount")
    ports = test["nginx"]["ports"]
    require(len(ports) == 1 and ports[0]["host_ip"] == "127.0.0.1"
            and str(ports[0]["published"]) == "8001"
            and all(str(p["published"]) != "8001" for s in live.values()
                    for p in s.get("ports", [])), "port")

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
                 or api["KAKAO_CLIENT_SECRET"] != other["KAKAO_CLIENT_SECRET"]), "Kakao")
    require(not api["OPENAI_API_KEY"] and not api["PACKING_MODEL"], "AI")
    tags = set()
    for service in ("backend", "frontend"):
        image = test[service]["image"]
        require(re.fullmatch(f"ghcr.io/haram8009/naneozim-{service}:staging-[0-9a-f]{{40}}", image)
                and image != live[service]["image"], service)
        tags.add(image.split(":")[-1])
    require(len(tags) == 1, "image revision")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("action", choices=["check", "up", "down"])
    parser.add_argument("production", type=Path)
    parser.add_argument("staging", type=Path)
    args = parser.parse_args()
    prod, stage = args.production.resolve(), args.staging.resolve()
    config = stage / ".env.staging"
    require(prod != stage and not (stage / ".env").exists() and not config.is_symlink()
            and not config.samefile(prod / ".env"), "environment files")
    with config.open() as source:
        fcntl.flock(source, fcntl.LOCK_EX)
        seen = set()
        for line in source:
            if not line.strip() or line.lstrip().startswith("#"):
                continue
            key, _, value = line.rstrip("\n").partition("=")
            require(key in ALLOWED - seen and re.fullmatch(r"[A-Za-z0-9_./:+@=-]*", value),
                    "environment keys or format")
            seen.add(key)
        validate(render(prod, False), render(stage, True))
        print("Staging isolation verified (Compose configuration only).", flush=True)
        if args.action == "up":
            compose(stage, True, "up", "-d", "--wait", "--wait-timeout", "180", "--pull", "always")
        elif args.action == "down":
            compose(stage, True, "down")


if __name__ == "__main__":
    try:
        main()
    except (KeyError, ValueError, OSError, subprocess.CalledProcessError):
        sys.exit("Staging command failed. Check files, permissions and Docker Compose.")
