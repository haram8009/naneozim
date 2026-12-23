#!/usr/bin/env bash
set -euo pipefail
work=$(mktemp -d)
trap 'python3 -c "import shutil,sys; shutil.rmtree(sys.argv[1])" "$work"' EXIT
root="$work/live"
incoming="$work/incoming"
mkdir -p "$root/nginx" "$root/docs" "$incoming/nginx" "$incoming/docs" "$work/bin"
export PATH="$work/bin:$PATH" CALLS="$work/calls" ROOT="$root" BOX="$work/box" LATE=0
mkdir "$BOX"
printf 'initial\n' > "$root/docker-compose.yml"
printf 'good\n' > "$root/nginx/default.conf"
printf 'updated\n' > "$incoming/docker-compose.yml"
printf 'new\n' > "$incoming/nginx/default.conf"
touch "$incoming/docs/"{index.html,swagger-initializer.js,openapi.yaml}
cat > "$work/bin/docker" <<'MOCK'
#!/usr/bin/env bash
echo "$*" >> "$CALLS"
withdrawal() { printf '%s  INFO 1 --- c.n.w.application.Withdrawal : 회원 탈퇴 userId=%s\n' "$(date -u +%Y-%m-%dT%H:%M:%S.000000000Z)" "$1" >> "$BOX/log"; }
case "$*" in
  *"config --format json") printf '{"services":{"nginx":{"image":"nginx:test"}},"networks":{"default":{"name":"test_default"}}}' ;;
  *"config --environment")
    [[ "$*" != *" -f "* || "$*" == *" --env-file $ROOT/.env "* ]] || exit 3
    printf 'PUBLIC_ORIGIN=https://example.test\n' ;;
  # 접속 기록 폴더가 없으면 nginx -t가 새 설정을 거부한다(#501)
  *"run --rm --network"*) [[ ! ${INVALID_CONFIG:-} && "$*" == *" --tmpfs /var/log/naneozim "* ]] ;;
  "compose ps -q"*) echo "${*: -1}" ;;
  inspect*) printf 'sha256:%064d\n' 1 ;;
  "ps "*) # backend 컨테이너. -a가 없으면 켜진 것만
    [[ -e "$BOX/log" ]] || exit 0
    [[ "$*" == "ps -a"* || ! -e "$BOX/stopped" ]] && echo old || true ;;
  "compose logs"*) printf 'backend | 켜지 못한 이유\nbackend | Withdrawal : 회원 탈퇴 userId=77\n' ;;
  logs*)
    [[ ! ${FAIL_LOGS:-} ]] || exit 1
    [[ ! ${FAIL_LOGS_STOPPED:-} || ! -e "$BOX/stopped" ]] || exit 1
    cat "$BOX/log" ;;
  # 멈추는 동안에도 마지막 탈퇴가 적힌다
  "stop old") withdrawal "$LATE"; touch "$BOX/stopped" ;;
  "start old") rm "$BOX/stopped" ;;
  *"up -d --wait"*)
    if [[ "$*" == *"--no-deps backend"* ]]; then
      # 새 컨테이너는 예전 로그를 지운다
      [[ -e "$BOX/stopped" ]] && : > "$BOX/log" && rm "$BOX/stopped"
    fi
    if [[ "${FAIL_BACKEND:-}" && "$*" == *"--no-deps backend"* ]] &&
      grep -Fq 'candidate-fail' "$ROOT/docker-compose.override.yml"; then exit 1; fi ;;
esac
MOCK
cat > "$work/bin/curl" <<'MOCK'
#!/usr/bin/env bash
case "${*: -1}" in
  https://example.test/)
    if [[ ${FRONTEND_HTTP_STATUS:-} ]] && grep -Fq ':redirect' "$ROOT/docker-compose.override.yml"; then
      printf '%s' "$FRONTEND_HTTP_STATUS"
    else
      printf '200'
    fi ;;
  https://example.test/api/actuator/health)
    if [[ ${FAIL_PUBLIC:-} && "$*" == *actuator* ]] &&
      grep -Fq candidate-public "$ROOT/docker-compose.override.yml"; then
      printf '{"status":"DOWN"}\n200'
    else
      printf '{"status":"UP"}\n200'
    fi ;;
  *) exit 1 ;;
esac
MOCK
# The development machine may lack flock. The integration test uses Linux's real flock.
cat > "$work/bin/flock" <<'MOCK'
#!/usr/bin/env bash
exit 0
MOCK
printf '#!/usr/bin/env bash\nexit 0\n' > "$work/bin/sleep"
chmod +x "$work/bin/"*
run_deploy() {
  bash "$(dirname "$0")/../deploy/release.sh" "$root" "$incoming" "$@"
}

run_deploy frontend ghcr.io/example/frontend:candidate-ok
grep -Fq 'candidate-ok' "$root/docker-compose.override.yml"
[[ $(cat "$root/nginx/default.conf") == good ]]

run_deploy backend ghcr.io/example/backend:candidate-good
grep -Fq 'candidate-good' "$root/docker-compose.override.yml"
grep -Fq 'candidate-ok' "$root/docker-compose.override.yml"
[[ $(cat "$root/nginx/default.conf") == new ]]

printf 'bad\n' > "$incoming/nginx/default.conf"
if INVALID_CONFIG=1 run_deploy backend ghcr.io/example/backend:candidate-invalid; then exit 1; fi
[[ $(cat "$root/nginx/default.conf") == new ]]
if FAIL_BACKEND=1 run_deploy backend ghcr.io/example/backend:candidate-fail 2> "$work/failed"; then exit 1; fi
# 저장소가 공개라 배포 로그도 공개다. 실패한 이유는 보이고 탈퇴한 계정 번호는 보이지 않는다 (#483)
grep -Fq '켜지 못한 이유' "$work/failed"
if grep -Fq 'userId=' "$work/failed"; then exit 1; fi
grep -Fq 'candidate-good' "$root/docker-compose.override.yml"
[[ $(cat "$root/nginx/default.conf") == new ]]
if FAIL_PUBLIC=1 run_deploy backend ghcr.io/example/backend:candidate-public; then exit 1; fi
grep -Fq 'candidate-good' "$root/docker-compose.override.yml"
[[ $(cat "$root/nginx/default.conf") == new ]]
if FRONTEND_HTTP_STATUS=302 run_deploy frontend ghcr.io/example/frontend:redirect; then exit 1; fi
grep -Fq 'candidate-ok' "$root/docker-compose.override.yml"
# Simulate a terminated backend deployment with a partially written live file.
printf 'backend\n' > "$root/.deploy/pending"
printf 'interrupted\n' > "$root/nginx/default.conf"
run_deploy frontend ghcr.io/example/frontend:after-interruption
[[ ! -e "$root/.deploy/pending" ]]
[[ $(cat "$root/nginx/default.conf") == new ]]
grep -Fq 'after-interruption' "$root/docker-compose.override.yml"
grep -Fq 'candidate-good' "$root/docker-compose.override.yml"
# 탈퇴한 계정 번호는 컨테이너를 바꾸기 전에 파일로 옮긴다 (#483)
ids() { cut -d' ' -f2 "$root/.deploy/withdrawals.txt" | tr '\n' ' '; }
[[ $(ids) == '' ]] || exit 1   # 컨테이너가 없던 위 배포들도 통과했다
withdrawal() { printf '%s : 회원 탈퇴 userId=%s\n' "$(date -u +%Y-%m-%dT%H:%M:%S.000000000Z)" "$1" >> "$BOX/log"; }
withdrawal 1
LATE=2 run_deploy backend ghcr.io/example/backend:keep-1
[[ $(ids) == '1 2 ' ]] || exit 1
# 프론트 배포는 backend를 멈추지 않는다
: > "$CALLS"
run_deploy frontend ghcr.io/example/frontend:keep-front
if grep -q '^stop' "$CALLS"; then exit 1; fi
# 되돌릴 때 버리는 컨테이너의 번호도 옮긴다
withdrawal 3
if FAIL_BACKEND=1 LATE=4 run_deploy backend ghcr.io/example/backend:candidate-fail; then exit 1; fi
[[ $(ids) == '1 2 3 4 4 ' || $(ids) == '1 2 3 4 ' ]] || exit 1
grep -Fq 'keep-1' "$root/docker-compose.override.yml" || exit 1
# 끊긴 배포를 복구할 때도 같다
withdrawal 5
echo backend > "$root/.deploy/pending"
LATE=6 run_deploy frontend ghcr.io/example/frontend:keep-recovered
[[ $(ids) == *'5 6 ' ]] || exit 1
# 옮기지 못하면 컨테이너도 설정도 바꾸지 않는다
withdrawal 7
before=$(ids); printf 'blocked\n' > "$incoming/nginx/default.conf"
for reason in FAIL_LOGS FAIL_LOGS_STOPPED; do
  : > "$CALLS"
  if env "$reason=1" LATE=8 bash "$(dirname "$0")/../deploy/release.sh" "$root" "$incoming" \
    backend ghcr.io/example/backend:blocked > "$work/out" 2>&1; then exit 1; fi
  if grep -q 'up -d' "$CALLS"; then exit 1; fi
  if grep -q blocked "$root/nginx/default.conf" "$root/docker-compose.override.yml"; then exit 1; fi
  [[ ! -e "$BOX/stopped" && ! -e "$root/.deploy/pending" ]] || exit 1
  grep -Fxq NANEOZIM_ROLLBACK=verified "$work/out" || exit 1
  grep -q 'userId=7' "$BOX/log" || exit 1
done
[[ $(ids) == "$before"* ]] || exit 1
# 다음 배포가 남은 줄을 옮긴다
LATE=9 run_deploy backend ghcr.io/example/backend:keep-2
[[ $(ids) == *'7 8 9 ' ]] || exit 1
echo 'Withdrawal records survive deploy, rollback and recovery; a failed transfer blocks the replacement.'
echo 'Frontend/backend deploy, invalid config, unhealthy container, public smoke rollback and interrupted recovery passed.'

cat > "$work/bin/ssh" <<'MOCK'
#!/usr/bin/env bash
set -e
tar -tf - > "$UPLOAD_FILES"
printf 'NANEOZIM_ROLLBACK=verified\n'
exit 1
MOCK
chmod +x "$work/bin/ssh"
export UPLOAD_FILES="$work/upload-files"
export GITHUB_OUTPUT="$work/github-output"
export TARGET=deployer@example.test DEPLOY_DIR=naneozim
repo=$(cd "$(dirname "$0")/../.." && pwd)
if (cd "$repo" && bash infra/deploy/upload.sh backend "ghcr.io/example/backend@sha256:$(printf '%064d' 1)"); then
  exit 1
fi
grep -Fxq infra/deploy/release.sh "$UPLOAD_FILES"
grep -Fxq backend/openapi.yaml "$UPLOAD_FILES"
grep -Fxq infra/deploy/withdrawals.py "$UPLOAD_FILES"
if (cd "$repo" && bash infra/deploy/upload.sh frontend "ghcr.io/example/frontend@sha256:$(printf '%064d' 1)"); then
  exit 1
fi
grep -Fxq infra/deploy/withdrawals.py "$UPLOAD_FILES"
grep -Fxq rollback=verified "$GITHUB_OUTPUT"
echo 'Upload preserves the deploy failure and reports verified recovery to Actions.'
