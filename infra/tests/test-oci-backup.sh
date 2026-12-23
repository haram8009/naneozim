#!/usr/bin/env bash
# 운영 타이머의 덤프 → OCI 업로드 경로를 합성 데이터로만 검사한다.
set -euo pipefail
src=$(cd "$(dirname "$0")/../host/backup" && pwd)
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
export HOME="$work/home" TMPDIR="$work/tmp" PATH="$work/bin:$PATH"
export BACKUP_OCI_NAMESPACE=test-namespace BACKUP_OCI_BUCKET=test-bucket
lib="$HOME/.local/lib/naneozim-backup"
mkdir -p "$HOME/naneozim" "$TMPDIR" "$work/bin" "$lib/venv/bin"
cp "$src/object_storage.py" "$lib/"
cat > "$work/bin/docker" <<'MOCK'
#!/usr/bin/env bash
set -eu
[[ "$*" == 'compose exec -T db pg_dump --lock-wait-timeout=5s -U naneozim -Fc naneozim' ]] || exit 90
echo dump >> calls
case "$SCENARIO" in
  partial) printf 'partial'; exit 11 ;;
  empty) exit 0 ;;
  *) printf 'synthetic archive' ;;
esac
MOCK
cat > "$lib/venv/bin/python" <<'MOCK'
#!/usr/bin/env bash
python3 -E -B -S "$@"
MOCK
chmod +x "$work/bin/docker" "$lib/venv/bin/python"

# 실제 SDK나 인스턴스 인증을 사용하지 않는다.
cat > "$lib/oci.py" <<'MOCK'
import os
import re
from types import SimpleNamespace

class Storage:
    def __init__(self, config, signer, timeout):
        pass

    def put_object(self, namespace, bucket, name, body, **options):
        with open("calls", "a") as calls:
            print("upload", file=calls)
        assert (namespace, bucket) == ("test-namespace", "test-bucket")
        assert re.fullmatch(r"naneozim/postgres/naneozim-\d{8}T\d{6}Z\.dump", name)
        assert options["if_none_match"] == "*"
        assert body.read() == b"synthetic archive"
        assert options["content_length"] == len(b"synthetic archive")
        if os.environ["SCENARIO"] == "upload-error":
            raise SystemExit(12)
        return SimpleNamespace(status=200)

auth = SimpleNamespace(signers=SimpleNamespace(InstancePrincipalsSecurityTokenSigner=lambda: None))
object_storage = SimpleNamespace(ObjectStorageClient=Storage)
MOCK

check_backup() {
  local scenario=$1 expected=$2 calls=$3 code=0
  : > "$HOME/naneozim/calls"
  SCENARIO="$scenario" bash "$src/backup.sh" > "$work/output" || code=$?
  if [[ $code != "$expected" || $(cat "$HOME/naneozim/calls") != "$calls" ]]; then
    echo "$scenario: expected exit $expected, got $code. Calls:" >&2
    cat "$HOME/naneozim/calls" >&2
    exit 1
  fi
  [[ -z $(find "$TMPDIR" -mindepth 1 -print -quit) ]] || {
    echo "$scenario: temporary archive left behind" >&2
    exit 1
  }
  if (( code != 0 )) && grep -q '^SHA256 ' "$work/output"; then
    echo "$scenario: checksum printed after failure" >&2
    exit 1
  fi
}

check_backup partial 11 dump
check_backup empty 1 dump
check_backup upload-error 12 $'dump\nupload'
check_backup success 0 $'dump\nupload'
name=$(sed -n 's|^Uploaded naneozim/postgres/\([^,]*\), HTTP 200.*|\1|p' "$work/output")
digest=$(printf 'synthetic archive' | sha256sum | awk '{print $1}')
[[ -n $name ]]
grep -Fxq "SHA256 $digest $name" "$work/output"
echo 'OCI backup success, partial dump, empty dump, upload failure and cleanup passed.'
