#!/usr/bin/env bash
set -euo pipefail
bash "$(dirname "$0")/test-oci-backup.sh"

# 기존 S3 백업 경로
work=$(mktemp -d)
trap 'python3 -c "import shutil,sys; shutil.rmtree(sys.argv[1])" "$work"' EXIT
export PATH="$work:$PATH" CALLS="$work/calls" BACKUP_S3_URI=s3://test-bucket/postgres BACKUP_DISCORD_WEBHOOK_URL=https://example.invalid/webhook
export TMPDIR="$work"
cat > "$work/docker" <<'MOCK'
#!/usr/bin/env bash
if [[ ${FAIL_DUMP:-} ]]; then exit 1; fi
[[ "$*" == *"pg_dump -U naneozim -Fc naneozim"* ]] || exit 2
printf 'test archive'
MOCK
cat > "$work/aws" <<'MOCK'
#!/usr/bin/env bash
echo upload >> "$CALLS"
[[ "$1 $2 $3" == "s3 cp --only-show-errors" ]] || exit 2
[[ -s "$4" && "$5" == s3://test-bucket/postgres/naneozim-*.dump ]] || exit 3
[[ ! ${FAIL_UPLOAD:-} ]]
MOCK
cat > "$work/curl" <<'MOCK'
#!/usr/bin/env bash
echo alert >> "$CALLS"
MOCK
chmod +x "$work/docker" "$work/aws" "$work/curl"

run_backup() { bash "$(dirname "$0")/../backup-postgres.sh"; }
run_backup
[[ $(cat "$CALLS") == upload ]]
: > "$CALLS"
if FAIL_DUMP=1 run_backup; then exit 1; fi
[[ $(cat "$CALLS") == alert ]]
: > "$CALLS"
if FAIL_UPLOAD=1 run_backup; then exit 1; fi
[[ $(cat "$CALLS") == $'upload\nalert' ]]
[[ -z $(find "$work" -name '*.dump' -print) ]]
echo 'Backup success, dump failure, upload failure, notification and cleanup passed.'
