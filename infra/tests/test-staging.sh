#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
prod=$work/live
stage=$work/stage
mkdir "$prod" "$stage"
cp docker-compose.yml "$prod/"
cp docker-compose.yml docker-compose.staging.yml "$stage/"
cat > "$prod/.env" <<'ENV'
PUBLIC_ORIGIN=https://live.example.test
DB_PASSWORD=production-fixture
KAKAO_CLIENT_ID=live-client
POSTHOG_KEY=phc_live
ENV
cat > "$work/valid" <<'ENV'
PUBLIC_ORIGIN=https://stage.example.test
DB_PASSWORD=staging-fixture
KAKAO_CLIENT_ID=stage-client
POSTHOG_KEY=phc_stage
BACKEND_IMAGE=ghcr.io/haram8009/naneozim-backend:staging-0123456789abcdef0123456789abcdef01234567
FRONTEND_IMAGE=ghcr.io/haram8009/naneozim-frontend:staging-0123456789abcdef0123456789abcdef01234567
ENV
cp "$work/valid" "$stage/.env.staging"
check() {
  python3 deploy/staging.py check "$prod" "$stage"
}
reject() {
  if check > "$work/log" 2>&1; then echo "accepted $1" >&2; exit 1; fi
  if grep -qE 'fixture|client|example.test' "$work/log"; then echo 'value leaked' >&2; exit 1; fi
}
check
python3 -B -m unittest discover -s tests -p test_staging_feedback.py
echo 'SHEETS_ID=live-fixture' >> "$prod/.env"
{ cat "$work/valid"; echo 'SHEETS_ID=stage-fixture'; echo 'FEEDBACK_DISCORD_ENABLED=false'; } > "$stage/.env.staging"
check
{ cat "$work/valid"; echo 'SHEETS_ID=live-fixture'; } > "$stage/.env.staging"
reject SHEETS_ID
{ cat "$work/valid"; echo 'FEEDBACK_DISCORD_ENABLED=true'; } > "$stage/.env.staging"
reject FEEDBACK_DISCORD_ENABLED
for bad in PUBLIC_ORIGIN=https://live.example.test PUBLIC_ORIGIN=https://LIVE.example.test PUBLIC_ORIGIN=http://stage.example.test \
  DB_PASSWORD=production-fixture KAKAO_CLIENT_ID=live-client BACKEND_IMAGE=backend:latest \
  COMPOSE_PROJECT_NAME=naneozim OPENAI_BASE_URL=https://ai.example.test/v1 PACKING_MODEL=disabled DISCORD_WEBHOOK_URL=disabled \
  POSTHOG_KEY=phc_live SHEETS_ID=https://example.test FEEDBACK_DISCORD_ENABLED=yes ANALYTICS_KEY=disabled; do
  { grep -v "^${bad%%=*}=" "$work/valid"; echo "$bad"; } > "$stage/.env.staging"
  reject "${bad%%=*}"
done
# 어드민 키는 양쪽 다 비어도 되고, 넣으면 운영과 달라야 한다. 운영 Compose에 아직 이름이 없어도 검사가 돈다
cp "$work/valid" "$stage/.env.staging"
echo 'KAKAO_ADMIN_KEY=live-client-admin' >> "$prod/.env"
check
echo 'KAKAO_ADMIN_KEY=live-client-admin' >> "$stage/.env.staging"
reject KAKAO_ADMIN_KEY
{ cat "$work/valid"; echo 'KAKAO_ADMIN_KEY=stage-client-admin'; } > "$stage/.env.staging"
check
sed '/KAKAO_ADMIN_KEY/d' docker-compose.yml > "$prod/docker-compose.yml"
check
cp docker-compose.yml "$prod/"
sed '/KAKAO_ADMIN_KEY/d' "$prod/.env" > "$work/clean"
mv "$work/clean" "$prod/.env"
# AI 키는 비어도 되고, 넣으면 운영과 달라야 한다. 직접 호출 제한은 검증에서만 풀린다
echo 'OPENAI_API_KEY=live-client-ai' >> "$prod/.env"
{ cat "$work/valid"; echo 'OPENAI_API_KEY=live-client-ai'; } > "$stage/.env.staging"
reject OPENAI_API_KEY
for url in https://api.openai.com/v1 https://gms.ssafy.io/gmsapi/api.openai.com/v1; do
  { cat "$work/valid"; echo 'OPENAI_API_KEY=stage-client-ai'; echo "OPENAI_BASE_URL=$url"; } > "$stage/.env.staging"
  check
done
grep -q 'AI_DIRECTONLY: "true"' docker-compose.yml
sed '/OPENAI_API_KEY/d' "$prod/.env" > "$work/clean"
mv "$work/clean" "$prod/.env"
cp "$work/valid" "$stage/.env.staging"
cat > "$prod/docker-compose.override.yml" <<'YAML'
volumes:
  db-data:
    name: naneozim-staging_db-data
YAML
reject volume
cat > "$prod/docker-compose.override.yml" <<'YAML'
volumes:
  access-log:
    name: naneozim-staging_access-log
YAML
reject 'access log volume'
cat > "$prod/docker-compose.override.yml" <<'YAML'
services:
  backend:
    image: ghcr.io/haram8009/naneozim-backend:staging-0123456789abcdef0123456789abcdef01234567
YAML
reject image
cat > "$prod/docker-compose.override.yml" <<'YAML'
services:
  backend:
    environment:
      PUBLIC_ORIGIN: https://STAGE.example.test:443/
YAML
reject host
echo 'NGINX_PORT=8001' >> "$prod/.env"
rm "$prod/docker-compose.override.yml"
reject port
sed '/NGINX_PORT/d' "$prod/.env" > "$work/clean"
mv "$work/clean" "$prod/.env"
mv "$stage/.env.staging" "$work/saved"
ln -s "$prod/.env" "$stage/.env.staging"
reject symlink
rm "$stage/.env.staging"
mv "$work/saved" "$stage/.env.staging"
if bash deploy/release.sh "$stage" "$work" frontend frontend:latest; then exit 1; fi
[[ ! -d "$stage/.deploy" ]]
PUBLIC_ORIGIN=https://live.example.test COMPOSE_PROJECT_NAME=naneozim check
for bad in 'networks: [default, live]' 'volumes: [live:/other]' 'ports: ["9988:8080"]'; do
  awk -v add="$bad" '{print} /^  backend:/{print "    " add}' docker-compose.staging.yml > "$stage/docker-compose.staging.yml"
  cat >> "$stage/docker-compose.staging.yml" <<'YAML'
networks:
  live: {external: true, name: naneozim_default}
volumes:
  live: {external: true, name: naneozim_db-data}
YAML
  reject "$bad"
done
cp docker-compose.staging.yml "$stage/"
# Render with the real Compose parser. Intercept every command that could change Docker.
mkdir "$work/bin"
printf '#!/usr/bin/env bash\nreal=%q\nreal_home=%q\n' "$(command -v docker)" "$HOME" > "$work/bin/docker"
cat >> "$work/bin/docker" <<'MOCK'
if [[ "$*" == *" up -d "* || "$*" == *" down" || "$1" == ps ]]; then
  python3 - <<'PYLOCK' || exit 2
import fcntl, pathlib
with (pathlib.Path.home() / ".naneozim-staging.lock").open("a") as lock:
    try:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
    except BlockingIOError:
        pass
    else:
        raise SystemExit("project lock missing")
PYLOCK
fi
case "$*" in
  *"config --format json") HOME="$real_home" exec "$real" "$@" ;;
  *" up -d "*)
    # 검사 직후 설정을 교체해도 두 번의 up은 모두 검증한 값으로 실행해야 한다.
    args=()
    for arg in "$@"; do
      [[ $arg != up ]] || break
      args+=("$arg")
    done
    HOME="$real_home" "$real" "${args[@]}" config --format json |
      python3 -c 'import json,sys; assert json.load(sys.stdin)["services"]["backend"]["environment"]["SHEETS_ID"] == "stage-fixture"' || exit 2
    echo "$*" >> calls ;;
  "ps -a "*naneozim-staging*)
    [[ ! -e .env.staging ]] || sed -i 's/^SHEETS_ID=.*/SHEETS_ID=live-fixture/' .env.staging
    cat owner ;;
  *" -p naneozim-staging -f - down") cat >/dev/null; echo "$*" >> calls ;;
  *) exit 2 ;;
esac
MOCK
cat > "$work/bin/curl" <<'MOCK'
#!/usr/bin/env bash
[[ "${*: -1}" == http://127.0.0.1:8001/api/actuator/health ]] || exit 2
cat health
MOCK
chmod +x "$work/bin/"*
export PATH="$work/bin:$PATH" HOME="$work"
echo '{"status":"UP"}' > "$stage/health"
run_stage() {
  if [[ $1 == up ]]; then
    { cat "$work/valid"; echo 'SHEETS_ID=stage-fixture'; } > "$stage/.env.staging"
  fi
  python3 deploy/staging.py "$1" "$prod" "$stage"
}
echo "$prod" > "$stage/owner"
if run_stage up; then echo 'accepted foreign owner' >&2; exit 1; fi
[[ ! -e "$stage/calls" ]]
: > "$stage/owner"
run_stage up
(cd "$stage" && pwd -P) > "$stage/owner"
run_stage up
grep -q -- '--force-recreate.*nginx' "$stage/calls"
echo '{"status":"DOWN"}' > "$stage/health"
if run_stage up; then exit 1; fi
rm "$prod/.env" "$stage/.env.staging"
echo "$prod" > "$stage/owner"
if run_stage down; then exit 1; fi
! grep -q ' down' "$stage/calls" || exit 1
(cd "$stage" && pwd -P) > "$stage/owner"
run_stage down
grep -q ' down' "$stage/calls"
[[ ! -e "$prod/calls" ]]
echo 'Staging isolation checks passed.'
