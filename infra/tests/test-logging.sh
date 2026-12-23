#!/usr/bin/env bash
# 운영·검증 Compose의 모든 컨테이너가 로그 회전 상한을 갖고(#206), DB가 행의 값을 로그에 남기지 않는지 본다(#774).
set -euo pipefail
cd "$(dirname "$0")/.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cat > "$work/env" <<'ENV'
PUBLIC_ORIGIN=https://live.example.test
DB_PASSWORD=fixture
KAKAO_CLIENT_ID=fixture
BACKEND_IMAGE=backend:fixture
FRONTEND_IMAGE=frontend:fixture
ENV
check() {
  docker compose --env-file "$work/env" --profile tunnel "$@" config --format json > "$work/config.json"
  python3 - "$work/config.json" <<'PY'
import json, sys
services = json.load(open(sys.argv[1]))["services"]
bad = []
for name, svc in sorted(services.items()):
    log = svc.get("logging") or {}
    opts = log.get("options") or {}
    if log.get("driver") != "json-file" or opts.get("max-size") != "10m" or opts.get("max-file") != "3":
        bad.append(f"{name}: {log or 'no logging'}")
if bad:
    sys.exit("log rotation missing:\n  " + "\n  ".join(bad))
if "log_error_verbosity=terse" not in (services["db"].get("command") or []):
    sys.exit("db must run with log_error_verbosity=terse")
print(f"log rotation ok: {', '.join(sorted(services))}")
PY
}
check -f docker-compose.yml
check -f docker-compose.yml -f docker-compose.staging.yml
