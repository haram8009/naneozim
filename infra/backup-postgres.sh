#!/usr/bin/env bash
set -Eeuo pipefail
umask 077

cd "$(dirname "${BASH_SOURCE[0]}")"
archive_dir=
archive=
step=configuration
cleanup() {
  local status=$?
  trap - EXIT
  if [[ -n "$archive_dir" ]]; then
    if [[ -f "$archive" ]]; then rm -- "$archive" || true; fi
    rmdir -- "$archive_dir" || true
  fi
  if (( status != 0 )); then
    printf 'PostgreSQL backup failed during %s\n' "$step" >&2
    if [[ -n "${BACKUP_DISCORD_WEBHOOK_URL:-}" ]]; then
      curl -fsS --max-time 15 --retry 2 -H 'Content-Type: application/json' \
        -d "{\"content\":\"naneozim PostgreSQL backup failed during $step\"}" \
        "$BACKUP_DISCORD_WEBHOOK_URL" >/dev/null || printf 'Backup alert delivery failed\n' >&2
    fi
  fi
  exit "$status"
}
trap cleanup EXIT

: "${BACKUP_DISCORD_WEBHOOK_URL:?Set the backup failure webhook}"
[[ "${BACKUP_S3_URI:-}" == s3://*/* && "${BACKUP_S3_URI#s3://}" != /* ]] || {
  printf 'Set BACKUP_S3_URI to an off-server bucket and prefix\n' >&2
  exit 1
}

step=dump
archive_dir=$(mktemp -d)
archive="$archive_dir/naneozim-$(date -u +%Y%m%dT%H%M%SZ).dump"
docker compose exec -T db pg_dump -U naneozim -Fc naneozim > "$archive"
test -s "$archive"

step=upload
set --
if [[ -n "${BACKUP_S3_ENDPOINT_URL:-}" ]]; then
  set -- --endpoint-url "$BACKUP_S3_ENDPOINT_URL"
fi
aws "$@" s3 cp --only-show-errors "$archive" "${BACKUP_S3_URI%/}/${archive##*/}"
printf 'Uploaded PostgreSQL backup %s\n' "${archive##*/}"
