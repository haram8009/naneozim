#!/usr/bin/env bash
set -euo pipefail
work=$(mktemp -d)
trap 'python3 -c "import shutil,sys; shutil.rmtree(sys.argv[1])" "$work"' EXIT
root="$work/live"
incoming="$work/incoming"
mkdir -p "$root/nginx" "$root/docs" "$incoming/nginx" "$incoming/docs" "$work/bin"
export PATH="$work/bin:$PATH" CALLS="$work/calls" ROOT="$root"
printf 'initial\n' > "$root/docker-compose.yml"
printf 'good\n' > "$root/nginx/default.conf"
printf 'updated\n' > "$incoming/docker-compose.yml"
printf 'new\n' > "$incoming/nginx/default.conf"
touch "$incoming/docs/"{index.html,swagger-initializer.js,openapi.yaml}
cat > "$work/bin/docker" <<'MOCK'
#!/usr/bin/env bash
echo "$*" >> "$CALLS"
case "$*" in
  *"config --format json") printf '{"services":{"nginx":{"image":"nginx:test"}},"networks":{"default":{"name":"test_default"}}}' ;;
  *"config --environment")
    [[ "$*" != *" -f "* || "$*" == *" --env-file $ROOT/.env "* ]] || exit 3
    printf 'PUBLIC_ORIGIN=https://example.test\n' ;;
  *"run --rm --network"*) [[ ! ${INVALID_CONFIG:-} ]] ;;
  *"ps -q"*) echo "${*: -1}" ;;
  inspect*) printf 'sha256:%064d\n' 1 ;;
  *"up -d --wait"*)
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
if FAIL_BACKEND=1 run_deploy backend ghcr.io/example/backend:candidate-fail; then exit 1; fi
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
grep -Fxq rollback=verified "$GITHUB_OUTPUT"
echo 'Upload preserves the deploy failure and reports verified recovery to Actions.'
