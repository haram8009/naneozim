#!/usr/bin/env bash
# infra/host의 iptables 규칙 만들기·합치기, .env 읽기, 백업 업로드의 설정 읽기를 검사한다.
set -euo pipefail
host="$(cd "$(dirname "$0")/../host" && pwd)"
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
# shellcheck source=infra/host/bootstrap.sh
source "$host/bootstrap.sh"
set +E

# 1. 기본값이면 지금 운영 서버의 INPUT 규칙과 같은 줄이 나온다
render_input_rules "$host/iptables/rules.v4" 22 '' > "$work/default.rules"
diff -u - "$work/default.rules" <<'EOF'
-A INPUT -m state --state RELATED,ESTABLISHED -j ACCEPT
-A INPUT -p icmp -j ACCEPT
-A INPUT -i lo -j ACCEPT
-A INPUT -p tcp -m state --state NEW -m tcp --dport 22 -j ACCEPT
-A INPUT -p tcp -m state --state NEW -m tcp --dport 80 -j ACCEPT
-A INPUT -p tcp -m state --state NEW -m tcp --dport 443 -j ACCEPT
-A INPUT -j REJECT --reject-with icmp-host-prohibited
EOF

# 2. SSH 포트와 허용 대역(문서용 예시 대역)을 주면 대역마다 한 줄
render_input_rules "$host/iptables/rules.v4" 2222 '192.0.2.0/24,198.51.100.7/32' > "$work/ssh.rules"
[[ $(grep -c -- '--dport 2222' "$work/ssh.rules") == 2 ]]
grep -qx -- '-A INPUT -s 192.0.2.0/24 -p tcp -m state --state NEW -m tcp --dport 2222 -j ACCEPT' "$work/ssh.rules"
grep -qx -- '-A INPUT -s 198.51.100.7/32 -p tcp -m state --state NEW -m tcp --dport 2222 -j ACCEPT' "$work/ssh.rules"
if grep -q '@' "$work/ssh.rules"; then exit 1; fi

# 3. 합치기는 filter 표의 INPUT 줄만 바꾸고, 다른 체인·표와 순서는 그대로 둔다. 두 번 합쳐도 같다
cat > "$work/current.v4" <<'EOF'
# cloud image header
*filter
:INPUT ACCEPT [0:0]
:FORWARD ACCEPT [0:0]
:OUTPUT ACCEPT [10:20]
:InstanceServices - [0:0]
-A INPUT -m state --state RELATED,ESTABLISHED -j ACCEPT
-A INPUT -p tcp -m state --state NEW -m tcp --dport 22 -j ACCEPT
-A INPUT -j REJECT --reject-with icmp-host-prohibited
-A FORWARD -j REJECT --reject-with icmp-host-prohibited
-A OUTPUT -o eth9 -j InstanceServices
-A InstanceServices -p udp -m udp --dport 123 -j ACCEPT
COMMIT
*nat
-A INPUT -j ACCEPT
COMMIT
EOF
merge_rules_v4 "$work/current.v4" "$work/default.rules" > "$work/merged.v4"
diff <(grep -v '^-A INPUT ' "$work/current.v4") <(grep -v '^-A INPUT ' "$work/merged.v4")
[[ $(sed -n '/^\*filter/,/^COMMIT/p' "$work/merged.v4" | grep '^-A INPUT ') == "$(cat "$work/default.rules")" ]]
[[ $(sed -n '/^\*nat/,/^COMMIT/p' "$work/merged.v4" | grep -c '^-A INPUT ') == 1 ]]
[[ $(sed -n '7p' "$work/merged.v4") == '-A INPUT -m state --state RELATED,ESTABLISHED -j ACCEPT' ]]
[[ $(sed -n '14p' "$work/merged.v4") == '-A FORWARD -j REJECT --reject-with icmp-host-prohibited' ]]
merge_rules_v4 "$work/merged.v4" "$work/default.rules" > "$work/merged-again.v4"
cmp -s "$work/merged.v4" "$work/merged-again.v4"

# INPUT 줄이 없으면 filter 표의 COMMIT 앞에 넣는다. filter 표가 없으면 실패한다
printf '*filter\n:INPUT ACCEPT [0:0]\nCOMMIT\n' > "$work/empty.v4"
merge_rules_v4 "$work/empty.v4" "$work/default.rules" > "$work/empty-merged.v4"
[[ $(tail -n 1 "$work/empty-merged.v4") == COMMIT && $(grep -c '^-A INPUT ' "$work/empty-merged.v4") == 7 ]]
printf '*nat\nCOMMIT\n' > "$work/nofilter.v4"
if merge_rules_v4 "$work/nofilter.v4" "$work/default.rules" > /dev/null; then exit 1; fi

# 4. .env 읽기: 마지막 값, 따옴표, 비슷한 이름은 무시
cat > "$work/.env" <<'EOF'
BACKUP_OCI_BUCKET=old
BACKUP_OCI_BUCKET="bucket-name"
BACKUP_OCI_BUCKET_X=wrong
# SSH_PORT=2222
EOF
[[ $(env_value BACKUP_OCI_BUCKET "$work/.env") == bucket-name ]]
[[ -z $(env_value SSH_PORT "$work/.env") ]]

# 5. 백업 업로드는 서버 .env의 네임스페이스·버킷을 쓰고, 없으면 OCI를 부르기 전에 멈춘다
mkdir -p "$work/fake/oci"
cat > "$work/fake/oci/__init__.py" <<'EOF'
import json, os, types
class _Client:
    def __init__(self, config, signer, timeout):
        self.config = config
    def put_object(self, namespace, bucket, name, body, **kw):
        with open(os.environ["CALLS"], "a") as f:
            f.write(json.dumps([namespace, bucket, name, self.config["region"], kw["if_none_match"]]) + "\n")
        return types.SimpleNamespace(status=200)
auth = types.SimpleNamespace(signers=types.SimpleNamespace(InstancePrincipalsSecurityTokenSigner=lambda: None))
object_storage = types.SimpleNamespace(ObjectStorageClient=_Client)
EOF
printf 'dump' > "$work/archive"
export CALLS="$work/calls"
upload() { PYTHONPATH="$work/fake" python3 "$host/backup/object_storage.py" put "$@" "$work/archive"; }
BACKUP_OCI_NAMESPACE=test-ns BACKUP_OCI_BUCKET=test-bucket upload naneozim-20260101T000000Z.dump > /dev/null
[[ $(cat "$CALLS") == '["test-ns", "test-bucket", "naneozim/postgres/naneozim-20260101T000000Z.dump", "ap-tokyo-1", "*"]' ]]
if BACKUP_OCI_BUCKET=test-bucket upload naneozim-20260101T000000Z.dump 2> "$work/err"; then exit 1; fi
grep -q BACKUP_OCI_NAMESPACE "$work/err"
if BACKUP_OCI_NAMESPACE=test-ns BACKUP_OCI_BUCKET=test-bucket upload ../escape.dump 2> /dev/null; then exit 1; fi
[[ $(wc -l < "$CALLS") == 1 ]]

# 6. 저장소의 호스트 파일에 비공개 값 자리가 비어 있다
if grep -rqE 'ocid1\.|User=[a-z]|/home/' "$host/systemd"; then exit 1; fi
grep -qx 'User=@DEPLOY_USER@' "$host/systemd/naneozim-postgres-backup.service"
grep -qx 'EnvironmentFile=@DEPLOY_HOME@/naneozim/.env' "$host/systemd/naneozim-postgres-backup.service"

# 7. 공백이 있는 SSH 제한을 전체 허용으로 해석하지 않는다.
printf '  SSH_ALLOW_CIDR = "192.0.2.0/24"  \n' >> "$work/.env"
[[ $(env_value SSH_ALLOW_CIDR "$work/.env") == 192.0.2.0/24 ]]
if (env_value SSH_ALLOW_CIDR "$work/missing.env") 2>/dev/null; then exit 1; fi
printf 'SSH_ALLOW_CIDR: 192.0.2.0/24\n' >> "$work/.env"
if (env_value SSH_ALLOW_CIDR "$work/.env") 2>/dev/null; then exit 1; fi

# 8. 호출자가 변경 없음(1)을 무시하더라도 복사 오류는 실행을 중단한다.
if (install() { return 1; }; put "$work/.env" "$work/dst" 600 "$(id -un)" || true) > "$work/put.log" 2>&1; then
  exit 1
fi
if grep -q '바꿈:' "$work/put.log"; then exit 1; fi

# 9. Caddy reload가 실패하면 같은 설정으로 재시도하고 성공 뒤에는 건너뛴다.
(
  caddy() { return 0; }
  put() {
    cmp -s "$1" "$work/Caddyfile" && return 1
    cp "$1" "$work/Caddyfile"
  }
  systemctl() {
    [[ $1 == reload ]] || return 0
    echo reload >> "$work/reloads"
    [[ -f $work/ready ]]
  }
  if (install_caddy "$work/Caddyfile") 2>/dev/null; then exit 1; fi
  touch "$work/ready"
  install_caddy "$work/Caddyfile"
  install_caddy "$work/Caddyfile"
  [[ $(wc -l < "$work/reloads") -eq 2 ]]
)

# 10. 감시 호출은 204만 성공으로 보고, 토큰을 명령 인자에 싣지 않는다. 토큰이 없으면 curl을 부르지 않는다
mkdir -p "$work/bin"
cat > "$work/bin/curl" <<'CURL'
#!/usr/bin/env bash
printf '%s\n' "$*" >> "$CURL_ARGS"
cat >> "$CURL_STDIN"
printf '%s' "${CURL_CODE:-204}"
CURL
chmod +x "$work/bin/curl"
export CURL_ARGS="$work/curl.args" CURL_STDIN="$work/curl.stdin"
PATH="$work/bin:$PATH" MONITOR_DISPATCH_TOKEN=test-token bash "$host/monitor/dispatch.sh"
grep -q 'actions/workflows/production-monitor.yml/dispatches' "$CURL_ARGS"
grep -q '{"ref":"main"}' "$CURL_ARGS"
if grep -q test-token "$CURL_ARGS"; then exit 1; fi
grep -qx 'header = "Authorization: Bearer test-token"' "$CURL_STDIN"
if PATH="$work/bin:$PATH" CURL_CODE=401 MONITOR_DISPATCH_TOKEN=test-token bash "$host/monitor/dispatch.sh" 2> "$work/err"; then exit 1; fi
grep -q 'HTTP 401' "$work/err"
: > "$CURL_ARGS"
if PATH="$work/bin:$PATH" MONITOR_DISPATCH_TOKEN= bash "$host/monitor/dispatch.sh" 2> /dev/null; then exit 1; fi
[[ ! -s $CURL_ARGS ]]
grep -qx 'User=@DEPLOY_USER@' "$host/systemd/naneozim-monitor-dispatch.service"
grep -qx 'OnCalendar=\*-\*-\* \*:07/10:00' "$host/systemd/naneozim-monitor-dispatch.timer"

# 11. 토큰이 없으면 타이머를 켜지 않고, 켜져 있었으면 끈다
(
  monitor_token=
  systemctl() { echo "$*" >> "$work/systemctl"; }   # is-enabled: 켜져 있다
  install_monitor_dispatch > /dev/null
  grep -qx 'disable -q --now naneozim-monitor-dispatch.timer' "$work/systemctl"
)

# 12. 매일 로그를 정리할 때 탈퇴한 계정 번호도 배포 사용자로 옮긴다. 배포 폴더의 파일을 root가 쓰지 않는다
(
  user=deployer home=/srv/deployer
  ensure_dir() { :; }
  systemctl() { :; }
  put() { [[ "$1" -ef "$work/$(basename "$2")" ]] || cp "$1" "$work/$(basename "$2")"; echo "$2 $3 $4" >> "$work/installed"; }
  install_log_prune
  grep -qx '/usr/local/lib/naneozim-logs/withdrawals.py 644 root' "$work/installed" || exit 1
  cmp -s "$host/../deploy/withdrawals.py" "$work/withdrawals.py" || exit 1
  grep -qx 'User=deployer' "$work/naneozim-withdrawals.service" || exit 1
  grep -qx 'ExecStart=/usr/bin/python3 /usr/local/lib/naneozim-logs/withdrawals.py /srv/deployer/naneozim/.deploy' \
    "$work/naneozim-withdrawals.service" || exit 1
  grep -qx 'Wants=naneozim-withdrawals.service' "$work/naneozim-log-prune.service" || exit 1
  if grep -q '@DEPLOY' "$work/naneozim-withdrawals.service"; then exit 1; fi
) || exit 1

echo 'Host iptables rendering and merge, .env parsing, backup upload, monitor dispatch settings passed.'
