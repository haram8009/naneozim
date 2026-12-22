#!/usr/bin/env bash
set -Eeuo pipefail
umask 077

cd "$1"
root=$PWD
# 운영 자동 배포가 검증 폴더의 Compose 기본값을 사용하지 않게 한다.
if [[ -e .env.staging || -L .env.staging || -e docker-compose.staging.yml ]]; then
  echo "Use staging.py for staging" >&2
  exit 2
fi
incoming=$2
service=$3
image=$4
case "$service" in backend|frontend) ;; *) exit 2 ;; esac
[[ "$image" =~ ^[a-zA-Z0-9./_:@-]+$ ]] || exit 2

state="$root/.deploy"
mkdir -p "$state"
exec 9>"$state/lock"
flock 9

# The default Compose override also pins the images used by manual compose commands.
override=docker-compose.override.yml
snapshot_files=(docker-compose.yml "$override" nginx/default.conf
  docs/index.html docs/swagger-initializer.js docs/openapi.yaml)
candidate=
last_good=
applying=0

copy_snapshot() {
  local from=$1 to=$2 path
  mkdir -p -m 755 "$to/nginx" "$to/docs" || return
  for path in "${snapshot_files[@]}"; do
    if [[ -f "$from/$path" ]]; then
      cp -- "$from/$path" "$to/$path" || return
      chmod 644 "$to/$path" || return
    elif [[ -f "$to/$path" ]]; then
      rm -- "$to/$path" || return
    fi
  done
}

write_images() {
  printf 'services:\n  backend:\n    image: "%s"\n  frontend:\n    image: "%s"\n' "$2" "$3" > "$1/$override"
}

running_image() {
  local container id alias
  container=$(docker compose ps -q "$1") || return
  [[ -n "$container" ]] || {
    printf 'Start %s before switching to the new deploy workflow\n' "$1" >&2
    return 1
  }
  id=$(docker inspect -f '{{.Image}}' "$container") || return
  alias="naneozim-local/$1:${id#sha256:}"
  docker tag "$id" "$alias" || return
  printf '%s\n' "$alias"
}

wait_public() {
  local attempt health frontend_status
  for attempt in $(seq 1 12); do
    if frontend_status=$(curl -fsS --proto '=https' --max-time 5 \
      -o /dev/null -w '%{http_code}' "$origin/") &&
      [[ "$frontend_status" == 200 ]] &&
      health=$(curl -fsS --proto '=https' --max-time 5 \
        -w '\n%{http_code}' "$origin/api/actuator/health") &&
      [[ "${health##*$'\n'}" == 200 ]] &&
      jq -e '.status == "UP"' <<< "${health%$'\n'*}" >/dev/null; then
      return 0
    fi
    printf 'Public smoke check failed (%s/12)\n' "$attempt" >&2
    sleep 5
  done
  return 1
}

apply_snapshot() {
  local snapshot=$1 app=$2
  copy_snapshot "$snapshot" "$root" &&
  if [[ "$app" == backend ]]; then
    # Compose may also contain a change to the frontend service definition.
    docker compose up -d --wait --wait-timeout 180 --no-deps backend frontend &&
    docker compose up -d --no-deps nginx &&
    docker compose exec -T nginx nginx -t &&
    docker compose exec -T nginx nginx -s reload
  else
    docker compose up -d --wait --wait-timeout 180 --no-deps frontend
  fi &&
  wait_public
}

finish() {
  local status=$1
  trap - EXIT
  trap '' HUP INT TERM
  # A signal can arrive between publishing the pointer and updating memory.
  if [[ -n "$candidate" && -f "$state/last-good" ]] &&
    [[ $(cat "$state/last-good") == "${candidate##*/}" ]]; then
    last_good=$candidate
    applying=0
  fi
  if (( applying && status )); then
    docker compose logs --tail 80 "$service" nginx >&2 || true
    if apply_snapshot "$last_good" "$service"; then
      rm -- "$state/pending"
      printf 'Deployment failed. Restored and verified %s\n' "${last_good##*/}" >&2
      sed -n '/    image:/p' "$last_good/$override" >&2
      printf 'NANEOZIM_ROLLBACK=verified\n'
    else
      printf 'Deployment and rollback failed. Recovery snapshot is %s\n' "$last_good" >&2
      printf 'NANEOZIM_ROLLBACK=failed\n'
    fi
  fi
  if [[ -n "$candidate" && "$candidate" != "$last_good" ]]; then
    rm -r -- "$candidate" || true
  fi
  exit "$status"
}
trap 'finish $?' EXIT
trap 'exit 130' HUP INT TERM

set --
if [[ -f "$state/last-good" ]]; then
  last_good="$state/$(cat "$state/last-good")"
  set -- -f "$last_good/docker-compose.yml"
fi
origin=$(docker compose --project-directory "$root" --env-file "$root/.env" "$@" \
  config --environment | sed -n 's/^PUBLIC_ORIGIN=//p')
origin=${origin%/}
[[ "$origin" == https://* ]] || { echo 'PUBLIC_ORIGIN must be the public HTTPS address' >&2; exit 1; }

if [[ -z "$last_good" ]]; then
  # Bootstrap from what is serving, so even the first new deployment can recover.
  wait_public
  last_good=$(mktemp -d "$state/release.XXXXXXXX")
  copy_snapshot "$root" "$last_good"
  backend_image=$(running_image backend)
  frontend_image=$(running_image frontend)
  write_images "$last_good" "$backend_image" "$frontend_image"
  printf '%s\n' "${last_good##*/}" > "$state/last-good.next"
  mv -f -- "$state/last-good.next" "$state/last-good"
fi

if [[ -f "$state/pending" ]]; then
  interrupted=$(cat "$state/pending")
  case "$interrupted" in backend|frontend) ;; *) exit 1 ;; esac
  apply_snapshot "$last_good" "$interrupted"
  rm -- "$state/pending"
fi

candidate=$(mktemp -d "$state/release.XXXXXXXX")
copy_snapshot "$last_good" "$candidate"
backend_image=$(sed -n '3s/.*image: "\([^"]*\)".*/\1/p' "$candidate/$override")
frontend_image=$(sed -n '5s/.*image: "\([^"]*\)".*/\1/p' "$candidate/$override")
if [[ "$service" == backend ]]; then
  backend_image=$image
  for path in docker-compose.yml nginx/default.conf docs/index.html docs/swagger-initializer.js docs/openapi.yaml; do
    cp -- "$incoming/$path" "$candidate/$path"
  done
else
  frontend_image=$image
fi
write_images "$candidate" "$backend_image" "$frontend_image"
compose_json=$(docker compose --project-directory "$root" --env-file "$root/.env" \
  -f "$candidate/docker-compose.yml" -f "$candidate/$override" config --format json)
if [[ "$service" == backend ]]; then
  nginx_image=$(jq -er '.services.nginx.image' <<< "$compose_json")
  # The existing network is required to resolve the current backend in nginx -t.
  network=$(jq -er '.networks.default.name' <<< "$compose_json")
  docker run --rm --network "$network" \
    --volume "$candidate/nginx/default.conf:/etc/nginx/conf.d/default.conf:ro" "$nginx_image" nginx -t
fi
printf 'Deploying %s %s\n' "$service" "$image"
docker pull "$image"

printf '%s\n' "$service" > "$state/pending.next"
mv -f -- "$state/pending.next" "$state/pending"
applying=1
apply_snapshot "$candidate" "$service"

previous=$last_good
printf '%s\n' "${candidate##*/}" > "$state/last-good.next"
mv -f -- "$state/last-good.next" "$state/last-good"
last_good=$candidate
applying=0
rm -- "$state/pending"
# Keep the last two verified release manifests. Older images can be pulled by digest.
printf '%s\n' "${previous##*/}" > "$state/previous"
for release in "$state"/release.*; do
  [[ "$release" == "$last_good" || "$release" == "$previous" ]] || rm -r -- "$release"
done
docker image prune -f --filter label=org.opencontainers.image.source=https://github.com/haram8009/naneozim ||
  printf 'Warning: unable to prune dangling naneozim images\n' >&2
printf 'Verified %s %s (%s)\n' "$service" "$image" "${last_good##*/}"
