#!/usr/bin/env bash
set -Eeuo pipefail
umask 077
cd "$HOME/naneozim"
install_dir="$HOME/.local/lib/naneozim-backup"
archive=$(mktemp)
trap 'rm -- "$archive"' EXIT
name="naneozim-$(date -u +%Y%m%dT%H%M%SZ).dump"
docker compose exec -T db pg_dump --lock-wait-timeout=5s -U naneozim -Fc naneozim > "$archive"
test -s "$archive"
"$install_dir/venv/bin/python" "$install_dir/object_storage.py" put "$name" "$archive"
sha256sum "$archive" | awk -v name="$name" '{print "SHA256 " $1 " " name}'
