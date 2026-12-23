#!/usr/bin/env bash
set -Eeuo pipefail

service=$1
image=$2
case "$service" in backend|frontend) ;; *) exit 2 ;; esac
[[ "$image" =~ @sha256:[a-f0-9]{64}$ ]] || exit 2
: "${TARGET:?}" "${DEPLOY_DIR:?}"

# The upload lives under the deployment directory so the server's snap Docker
# can read staged bind mounts. It becomes live only inside release.sh's lock.
remote_script='
set -euo pipefail
cd "$1"
root=$PWD
mkdir -p .deploy
stage=$(mktemp -d "$root/.deploy/upload.XXXXXXXX")
trap '\''rm -r -- "$stage"'\'' EXIT
tar -xf - -C "$stage"
if [[ "$2" == backend ]]; then
  mv -- "$stage/backend/openapi.yaml" "$stage/infra/docs/openapi.yaml"
fi
bash "$stage/infra/deploy/release.sh" "$root" "$stage/infra" "$2" "$3"
'
printf -v remote_command 'bash -c %q -- %q %q %q' "$remote_script" "$DEPLOY_DIR" "$service" "$image"
files=(infra/deploy/release.sh infra/deploy/withdrawals.py)
if [[ "$service" == backend ]]; then
  files+=(infra/docker-compose.yml infra/nginx/default.conf
    infra/docs/index.html infra/docs/swagger-initializer.js backend/openapi.yaml)
fi
# Include the spec at its repository path, then install it beside the Swagger files on arrival.
deploy_log=$(mktemp)
trap 'rm -- "$deploy_log"' EXIT
status=0
tar -cf - "${files[@]}" |
  ssh -i ~/.ssh/id_deploy -o BatchMode=yes -o ConnectTimeout=15 "$TARGET" "$remote_command" 2>&1 |
  tee "$deploy_log" || status=$?
if [[ -n "${GITHUB_OUTPUT:-}" ]]; then
  rollback=$(sed -nE 's/^NANEOZIM_ROLLBACK=(verified|failed)$/\1/p' "$deploy_log" | tail -1)
  printf 'rollback=%s\n' "${rollback:-unknown}" >> "$GITHUB_OUTPUT"
fi
exit "$status"
