#!/usr/bin/env bash
# 운영 서버(Ubuntu arm64)에 호스트 설정을 둔다: Docker·Compose, flock·curl·jq, Caddy, iptables, PostgreSQL 백업 타이머,
# 운영 감시 호출 타이머, 30일 지난 로그 정리 타이머.
# 다시 실행해도 결과가 같다. 이미 같은 파일과 상태면 아무것도 바꾸지 않는다.
#
#   sudo infra/host/bootstrap.sh                       # sudo를 부른 사용자가 배포 사용자
#   sudo DEPLOY_USER=<배포 사용자> infra/host/bootstrap.sh
#
# 비공개 값은 배포 사용자의 ~/naneozim/.env에서 읽는다(이름은 infra/.env.example).
set -Eeuo pipefail
umask 022

here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
changes=()

say() { printf '%s\n' "$*"; }
die() { printf 'bootstrap: %s\n' "$*" >&2; exit 1; }
changed() { changes+=("$1"); say "바꿈: $1"; }

# .env에서 KEY의 마지막 값을 읽는다. 감싼 따옴표는 벗긴다. 파일을 셸로 실행하지 않는다.
env_value() {
  local line
  line=$(awk -v key="$1" '
    { sub(/^[[:space:]]*/, ""); sub(/^export[[:space:]]+/, "") }
    $0 ~ ("^" key "([^[:alnum:]_]|$)") {
      if (!sub("^" key "[[:space:]]*=[[:space:]]*", "")) exit 2
      sub(/[[:space:]]*$/, "")
      value = $0
    }
    END { print value }' "$2") || die "$2에서 $1 값을 읽지 못했다"
  if [[ $line == \"*\" || $line == \'*\' ]]; then line=${line:1:${#line}-2}; fi
  printf '%s' "$line"
}

# rules.v4 조각에서 `-A INPUT` 줄을 만든다. $1: 조각 파일, $2: SSH 포트, $3: 쉼표로 나눈 SSH 허용 대역(없으면 빈 값)
render_input_rules() {
  awk -v port="$2" -v sources="$3" '
    /^-A INPUT / {
      gsub(/@SSH_PORT@/, port)
      if ($0 ~ /@SSH_SOURCE@/) {
        n = split(sources, list, ",")
        if (n == 0) { sub(/@SSH_SOURCE@/, ""); print; next }
        for (i = 1; i <= n; i++) { line = $0; sub(/@SSH_SOURCE@/, "-s " list[i] " ", line); print line }
        next
      }
      print
    }' "$1"
}

# 전체 rules.v4($1)의 filter 표에서 `-A INPUT` 줄만 $2의 줄로 바꿔 출력한다. 다른 줄과 순서는 그대로 둔다.
merge_rules_v4() {
  awk -v rules_file="$2" '
    BEGIN { while ((getline line < rules_file) > 0) rules = rules line "\n" }
    /^\*/ { table = $0 }
    table == "*filter" && /^-A INPUT / { if (!done) { printf "%s", rules; done = 1 } next }
    table == "*filter" && /^COMMIT/ && !done { printf "%s", rules; done = 1 }
    { print }
    END { if (!done) exit 3 }' "$1"
}

# 파일이 내용·권한·주인까지 같으면 1(바꾸지 않음), 다르면 설치하고 0
put() {
  local src=$1 dst=$2 mode=$3 owner=$4 group
  group=$(id -gn "$owner") || die "그룹 조회 실패: $owner"
  if [[ -f $dst ]] && cmp -s "$src" "$dst" && [[ $(stat -c '%a %U:%G' "$dst") == "$mode $owner:$group" ]]; then
    return 1
  fi
  install -m "$mode" -o "$owner" -g "$group" "$src" "$dst" || die "설치 실패: $dst"
  changed "$dst"
}

ensure_dir() {
  [[ -d $1 ]] && return 0
  install -d -m "$2" -o "$3" -g "$(id -gn "$3")" "$1"
  changed "$1/"
}

enable_now() {
  systemctl is-enabled -q "$1" || { systemctl enable -q "$1"; changed "systemctl enable $1"; }
  systemctl is-active -q "$1" || { systemctl start "$1"; changed "systemctl start $1"; }
}

install_packages() {
  local need=() pkg
  for pkg in caddy iptables-persistent util-linux curl jq python3-venv; do
    [[ $(dpkg-query -W -f='${Status}' "$pkg" 2>/dev/null || true) == 'install ok installed' ]] || need+=("$pkg")
  done
  ((${#need[@]})) || return 0
  # 설치 중 지금 규칙(Docker 체인 포함)을 rules.v4에 저장하지 않게 한다
  debconf-set-selections <<'EOF'
iptables-persistent iptables-persistent/autosave_v4 boolean false
iptables-persistent iptables-persistent/autosave_v6 boolean false
EOF
  apt-get update -q
  DEBIAN_FRONTEND=noninteractive apt-get install -y -q --no-install-recommends "${need[@]}"
  changed "apt: ${need[*]}"
}

install_docker() {
  local restart=
  if ! command -v docker >/dev/null && [[ ! -x /snap/bin/docker ]]; then
    snap install docker
    changed "snap: docker"
  fi
  if ! getent group docker >/dev/null; then
    groupadd --system docker
    changed "group docker"
    restart=1
  fi
  if [[ " $(id -nG "$user") " != *' docker '* ]]; then
    usermod -aG docker "$user"
    changed "docker 그룹에 배포 사용자 추가(다시 로그인해야 적용)"
  fi
  if [[ $restart ]] && snap list docker >/dev/null 2>&1; then snap restart docker; fi
  PATH="$PATH:/snap/bin" docker compose version >/dev/null || die 'docker compose를 찾지 못했다'
}

install_caddy() {
  local src="$here/caddy/Caddyfile" dst=${1:-/etc/caddy/Caddyfile}
  local pending="$dst.reload-pending"
  if ! cmp -s "$src" "$dst"; then
    # 검사가 root 홈에 파일을 남기지 않게 작업 폴더를 쓴다
    HOME="$work" XDG_DATA_HOME="$work" XDG_CONFIG_HOME="$work" \
      caddy validate --adapter caddyfile --config "$src" >/dev/null 2>&1 \
      || die 'Caddyfile 검사 실패: caddy validate로 확인한다'
  fi
  enable_now caddy
  # 파일이 같아도 이전 실행에서 reload가 실패했다면 다시 적용한다.
  if put "$src" "$dst" 644 root || [[ -e $pending ]]; then
    touch "$pending"
    systemctl reload caddy || die "Caddy 설정 적용 실패"
    rm -f -- "$pending"
  fi
}

install_iptables() {
  local rules=/etc/iptables/rules.v4 input="$work/input.rules" merged="$work/rules.v4"
  render_input_rules "$here/iptables/rules.v4" "$ssh_port" "$ssh_cidrs" > "$input"

  # 부팅 때 읽는 파일: INPUT 줄만 바꾼다
  if [[ -f $rules ]]; then
    cp -- "$rules" "$work/current.v4"
  else
    printf '*filter\n:INPUT ACCEPT [0:0]\n:FORWARD ACCEPT [0:0]\n:OUTPUT ACCEPT [0:0]\nCOMMIT\n' > "$work/current.v4"
  fi
  merge_rules_v4 "$work/current.v4" "$input" > "$merged" || die "$rules에 filter 표가 없다"
  iptables-restore --test < "$merged" || die '합친 rules.v4를 iptables-restore가 읽지 못했다'
  ensure_dir /etc/iptables 755 root
  if [[ -f $rules ]] && ! cmp -s "$rules" "$merged" && [[ ! -e $rules.before-bootstrap ]]; then
    cp -p -- "$rules" "$rules.before-bootstrap"
  fi
  put "$merged" "$rules" 644 root || true
  systemctl is-enabled -q netfilter-persistent \
    || { systemctl enable -q netfilter-persistent; changed 'systemctl enable netfilter-persistent'; }

  # 지금 규칙: INPUT만 한 번에 바꾼다. netfilter-persistent reload는 Docker 체인까지 지우므로 쓰지 않는다
  if [[ $(iptables -S INPUT | grep '^-A INPUT ' || true) != "$(cat "$input")" ]]; then
    { printf '*filter\n-F INPUT\n'; cat "$input"; printf 'COMMIT\n'; } | iptables-restore --noflush
    changed 'iptables INPUT'
  fi
}

install_backup() {
  local lib="$home/.local/lib/naneozim-backup" spec unit
  ensure_dir "$home/.local" 700 "$user"
  ensure_dir "$home/.local/lib" 700 "$user"
  ensure_dir "$lib" 700 "$user"
  put "$here/backup/backup.sh" "$lib/backup.sh" 600 "$user" || true
  put "$here/backup/object_storage.py" "$lib/object_storage.py" 600 "$user" || true

  if [[ ! -x $lib/venv/bin/python ]]; then
    runuser -u "$user" -- python3 -m venv "$lib/venv"
    changed "$lib/venv"
  fi
  while read -r spec; do
    [[ -z $spec || $spec == \#* ]] && continue
    if ! grep -qxF -- "$spec" <<< "$(runuser -u "$user" -- "$lib/venv/bin/pip" freeze 2>/dev/null || true)"; then
      runuser -u "$user" -- "$lib/venv/bin/pip" install -q "$spec"
      changed "pip: $spec"
    fi
  done < "$here/backup/requirements.txt"

  local reload=
  for unit in naneozim-postgres-backup.service naneozim-postgres-backup.timer; do
    sed -e "s|@DEPLOY_USER@|$user|g" -e "s|@DEPLOY_HOME@|$home|g" "$here/systemd/$unit" > "$work/$unit"
    if put "$work/$unit" "/etc/systemd/system/$unit" 600 root; then reload=1; fi
  done
  if [[ $reload ]]; then systemctl daemon-reload; fi
  enable_now naneozim-postgres-backup.timer
}

# 나너짐 컨테이너의 30일 지난 로그를 매일 지우는 타이머(#395). root로 돌므로 스크립트도 root 소유 폴더에 둔다.
# 같은 타이머가 배포 사용자로 탈퇴한 계정 번호를 파일로 옮긴다(#483).
install_log_prune() {
  local lib=/usr/local/lib/naneozim-logs unit reload=
  ensure_dir "$lib" 755 root
  put "$here/log-retention/prune.py" "$lib/prune.py" 644 root || true
  put "$here/../deploy/withdrawals.py" "$lib/withdrawals.py" 644 root || true
  for unit in naneozim-withdrawals.service naneozim-log-prune.service naneozim-log-prune.timer; do
    sed -e "s|@DEPLOY_USER@|$user|g" -e "s|@DEPLOY_HOME@|$home|g" "$here/systemd/$unit" > "$work/$unit"
    if put "$work/$unit" "/etc/systemd/system/$unit" 644 root; then reload=1; fi
  done
  if [[ $reload ]]; then systemctl daemon-reload; fi
  enable_now naneozim-log-prune.timer
}

# 운영 감시 워크플로를 10분마다 부르는 타이머(#330). 토큰이 없으면 켜지 않고, 켜져 있었으면 끈다.
install_monitor_dispatch() {
  local lib unit reload= timer=naneozim-monitor-dispatch.timer
  if [[ -z $monitor_token ]]; then
    if systemctl is-enabled -q "$timer" 2>/dev/null; then
      systemctl disable -q --now "$timer"
      changed "systemctl disable $timer"
    fi
    say "MONITOR_DISPATCH_TOKEN이 없어 운영 감시 호출 타이머를 켜지 않는다"
    return 0
  fi
  lib="$home/.local/lib/naneozim-monitor"
  ensure_dir "$home/.local" 700 "$user"
  ensure_dir "$home/.local/lib" 700 "$user"
  ensure_dir "$lib" 700 "$user"
  put "$here/monitor/dispatch.sh" "$lib/dispatch.sh" 600 "$user" || true
  for unit in naneozim-monitor-dispatch.service "$timer"; do
    sed -e "s|@DEPLOY_USER@|$user|g" -e "s|@DEPLOY_HOME@|$home|g" "$here/systemd/$unit" > "$work/$unit"
    if put "$work/$unit" "/etc/systemd/system/$unit" 600 root; then reload=1; fi
  done
  if [[ $reload ]]; then systemctl daemon-reload; fi
  enable_now "$timer"
}

main() {
  [[ $EUID -eq 0 ]] || die 'root로 실행한다(sudo)'
  user=${DEPLOY_USER:-${SUDO_USER:-}}
  [[ -n $user && $user != root ]] || die 'DEPLOY_USER를 주거나 배포 사용자로 sudo를 부른다'
  home=$(getent passwd "$user" | cut -d: -f6)
  [[ -n $home && -d $home ]] || die "배포 사용자의 홈이 없다"
  local env_file="$home/naneozim/.env"
  [[ -f $env_file ]] || die "$env_file이 없다. infra/.env.example을 복사해 채운다"

  # 바꾸기 전에 값을 모두 검사한다
  ssh_port=$(env_value SSH_PORT "$env_file"); ssh_port=${ssh_port:-22}
  ssh_cidrs=$(env_value SSH_ALLOW_CIDR "$env_file")
  local namespace bucket
  namespace=$(env_value BACKUP_OCI_NAMESPACE "$env_file")
  bucket=$(env_value BACKUP_OCI_BUCKET "$env_file")
  monitor_token=$(env_value MONITOR_DISPATCH_TOKEN "$env_file")
  if ! [[ $ssh_port =~ ^[0-9]+$ ]] || ((ssh_port < 1 || ssh_port > 65535)); then die 'SSH_PORT가 포트 번호가 아니다'; fi
  [[ -z $ssh_cidrs || $ssh_cidrs =~ ^([0-9]{1,3}(\.[0-9]{1,3}){3}/[0-9]{1,2})(,[0-9]{1,3}(\.[0-9]{1,3}){3}/[0-9]{1,2})*$ ]] \
    || die 'SSH_ALLOW_CIDR는 a.b.c.d/n을 쉼표로 이은 값이다'
  [[ -n $namespace && -n $bucket ]] || die "$env_file에 BACKUP_OCI_NAMESPACE와 BACKUP_OCI_BUCKET을 채운다"
  if command -v sshd >/dev/null && ! grep -qx "port $ssh_port" <<< "$(sshd -T 2>/dev/null || true)"; then
    die "sshd가 $ssh_port 포트를 쓰지 않는다. 방화벽이 SSH를 막지 않게 SSH_PORT를 맞춘다"
  fi

  cd /   # runuser로 부르는 python·pip가 root 홈을 작업 폴더로 쓰지 않게 한다
  work=$(mktemp -d)
  trap 'rm -rf -- "$work"' EXIT

  install_packages
  install_docker
  install_caddy
  install_iptables
  install_backup
  install_monitor_dispatch
  install_log_prune

  if ((${#changes[@]})); then say "바뀐 것 ${#changes[@]}개"; else say '바뀐 것 없음'; fi
}

if [[ ${BASH_SOURCE[0]} == "$0" ]]; then main "$@"; fi
