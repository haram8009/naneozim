#!/usr/bin/env bash
# 로그에 초대 토큰·인증 코드가 남지 않고, 30일이 지난 줄을 지우는지 본다 (#395).
# IP와 접속 시각만 적는 기록은 따로 3개월을 채우고 지운다 (#501).
set -euo pipefail
cd "$(dirname "$0")/../.."
work=$(mktemp -d)
name="naneozim-logtest-$$"
cleanup() {
  docker rm -f "$name-edge" "$name-front" "$name-caddy" >/dev/null 2>&1 || true
  docker network rm "$name" >/dev/null 2>&1 || true
  rm -rf -- "$work"
}
trap cleanup EXIT
fail() { echo "$*" >&2; exit 1; }

# 1. 30일 정리: 나너짐 컨테이너의 로그에서 오래된 줄만 지운다
mkdir -p "$work/bin" "$work/ours" "$work/other"
day() { python3 -c 'import datetime,sys; print((datetime.datetime.now(datetime.timezone.utc)-datetime.timedelta(days=float(sys.argv[1]))).strftime("%Y-%m-%dT%H:%M:%S.123456789Z"))' "$1"; }
line() { printf '{"log":"%s\\n","stream":"stdout","time":"%s"}\n' "$1" "$(day "$2")"; }
log="$work/ours/c-json.log"
{ line old 40; line edge 29.5; line kept 28; line now 0; } > "$log"
{ line rotated-old 60; line rotated-kept 20; } > "$log.1"
line all-old 90 > "$log.2"
line other-old 90 > "$work/other/c-json.log"
cp "$work/other/c-json.log" "$work/other.before"
cat > "$work/bin/docker" <<'MOCK'
#!/usr/bin/env bash
case "$1" in
  ps) [[ "$*" == *"label=com.docker.compose.project=naneozim"* ]] && [[ "$*" != *staging* ]] && echo ours; exit 0 ;;
  inspect) [[ "${*: -1}" == ours ]] || exit 9; echo "$LOG" ;;
  volume)
    case "$2" in
      ls) [[ "$*" == *"label=com.docker.compose.project=naneozim "* && "$*" == *"label=com.docker.compose.volume=access-log"* ]] \
        && echo ours-access; exit 0 ;;
      inspect) [[ "${*: -1}" == ours-access ]] || exit 9; echo "$ACCESS" ;;
    esac ;;
  # Nginx는 USR1을 받으면 로그 파일을 새로 연다
  kill) [[ "$*" == 'kill --signal=USR1 ours' ]] || exit 9; echo reopened >> "$ACCESS/access.log" ;;
esac
MOCK
chmod +x "$work/bin/docker"
# Docker가 열어 둔 파일(O_APPEND)에 정리 뒤에도 이어 쓰는지 본다
exec 7>>"$log"
mkdir "$work/access"
access="$work/access/access.log"
cut_on() { echo "$work/access/access-$(day "$1" | cut -c1-19 | tr -d :-).log"; }
echo today > "$access"
expired=$(cut_on 92.5); kept=$(cut_on 91.5)
echo expired > "$expired"; echo kept > "$kept"; echo other > "$work/access/notes.txt"
prune() { PATH="$work/bin:$PATH" LOG="$log" ACCESS="$work/access" python3 infra/host/log-retention/prune.py; }
prune
line after 0 >&7
[[ ! -e "$expired" && -e "$kept" && -e "$work/access/notes.txt" ]] || fail 'access records: wrong files deleted'
[[ $(cat "$access") == reopened ]] || fail 'access record was not rotated'
[[ $(cat "$work/access/"access-*.log | sort | xargs) == 'kept today' ]] || fail 'access record lost'
logs() { python3 -c 'import json,sys; print(" ".join(json.loads(l)["log"].strip() for l in open(sys.argv[1])))' "$1"; }
[[ $(logs "$log") == 'kept now after' ]] || fail "active log: $(logs "$log")"
[[ $(logs "$log.1") == 'rotated-kept' ]] || fail "rotated log: $(logs "$log.1")"
[[ ! -e "$log.2" ]] || fail 'expired rotated log remains'
cmp -s "$work/other/c-json.log" "$work/other.before" || fail 'other project log changed'
cp "$log" "$work/again"; prune; cmp -s "$log" "$work/again" || fail 'second run changed the log'

# 2. 접속 로그: 요청은 502여도 기록 모양은 같다
secret=SECRETtoken_123
# Docker DNS(127.0.0.11)는 사용자 네트워크에만 있다
docker network create "$name" >/dev/null
{ echo 'load_module modules/ngx_http_js_module.so;'; docker run --rm nginx:1.29-alpine cat /etc/nginx/nginx.conf; } > "$work/nginx.conf"
docker run -d --network "$name" --name "$name-edge" --tmpfs /var/log/naneozim --add-host backend:127.0.0.1 --add-host frontend:127.0.0.1 -p 127.0.0.1::80 \
  -v "$PWD/infra/nginx/default.conf:/etc/nginx/conf.d/default.conf:ro" nginx:1.29-alpine >/dev/null
docker run -d --network "$name" --name "$name-front" --add-host backend:127.0.0.1 -p 127.0.0.1::80 \
  -v "$work/nginx.conf:/etc/nginx/nginx.conf:ro" -v "$PWD/frontend/nginx.conf:/etc/nginx/conf.d/default.conf:ro" \
  -v "$PWD/frontend/nginx/invite-og.js:/etc/nginx/njs/invite-og.js:ro" nginx:1.29-alpine >/dev/null
# 검증 주소(#333)도 인증서를 받으러 나가지 않게 HTTP로 바꾼다
docker run -d --network "$name" --name "$name-caddy" -p 127.0.0.1::80 \
  -v "$PWD/infra/host/caddy/Caddyfile:/src:ro" caddy:2.6.2 \
  sh -c "sed -e 's/^naneozim.duckdns.org/:80/' -e 's/^naneozim-stage/http:\/\/&/' /src > /tmp/Caddyfile && exec caddy run --adapter caddyfile --config /tmp/Caddyfile" >/dev/null
request() {
  local url path
  url="http://$(docker port "$1" 80 | head -1)" || { docker logs "$1" >&2; fail "$1 did not start"; }
  curl -s -m 3 -o /dev/null --retry 10 --retry-delay 1 --retry-all-errors "$url/ready"
  for path in "/api/invites/$secret" "/api/invites/$secret/join" "/invites/$secret" "/invites/$secret/name" \
    "/%69nvites/$secret" "/api/auth/kakao/callback?code=$secret&state=$secret"; do
    curl -s -m 3 -o /dev/null -e "https://example.test/invites/$secret" "$url$path"
  done
}
for target in edge front caddy; do request "$name-$target"; done
for target in edge front caddy; do
  docker logs "$name-$target" > "$work/$target.log" 2>&1
  [[ $(docker inspect -f '{{.State.Running}}' "$name-$target") == true ]] || { cat "$work/$target.log" >&2; fail "$target stopped"; }
  if grep -q "$secret" "$work/$target.log"; then grep -m2 "$secret" "$work/$target.log" >&2; fail "secret logged: $target"; fi
done
# 3개월 두는 기록에는 시각과 IP만 있다. 주소, 상태, 브라우저, Referer는 없다
curl -s -m 3 -o /dev/null -A 'agent-to-omit' -H 'X-Forwarded-For: 203.0.113.9' "http://$(docker port "$name-edge" 80 | head -1)/trips/omit"
# 위조한 값에 IP가 아닌 글자가 있으면 연결한 상대의 IP만 적는다
curl -s -m 3 -o /dev/null -H 'X-Forwarded-For: name-to-omit 010-1234' "http://$(docker port "$name-edge" 80 | head -1)/"
docker exec "$name-edge" cat /var/log/naneozim/access.log > "$work/access.log"
grep -qE '^[0-9-]{10}T[0-9:]{8}\+00:00 203\.0\.113\.9, [0-9.]+$' "$work/access.log" || fail "access record format: $(tail -1 "$work/access.log")"
if grep -vqE '^[0-9-]{10}T[0-9:]{8}\+00:00 [0-9a-f.:, ]+$' "$work/access.log"; then fail 'access record has more than time and IP'; fi
# 파일을 옮기고 USR1을 보내면 새 파일에 이어 적는다
docker exec "$name-edge" mv /var/log/naneozim/access.log /var/log/naneozim/moved.log
docker kill --signal=USR1 "$name-edge" >/dev/null; sleep 1
curl -s -m 3 -o /dev/null "http://$(docker port "$name-edge" 80 | head -1)/"
[[ $(docker exec "$name-edge" sh -c 'wc -l < /var/log/naneozim/access.log') -eq 1 ]] || fail 'nginx did not reopen the access record'
# 장애를 찾을 정보는 남는다
grep -q 'GET /api/invites/\*\*\*/join" 502' "$work/edge.log" || fail 'access log lost the path or status'
grep -q 'GET /api/auth/kakao/callback" 502' "$work/edge.log" || fail 'callback path missing'
# 검증 주소는 8001로만, 나머지는 운영 8000으로 간다
curl -s -m 3 -o /dev/null -H 'Host: naneozim-stage.duckdns.org' "http://$(docker port "$name-caddy" 80 | head -1)/"
docker logs "$name-caddy" > "$work/stage.log" 2>&1
[[ $(grep -c '127.0.0.1:8001' "$work/stage.log") -eq 1 ]] && ! grep -q '127.0.0.1:8001' "$work/caddy.log" || fail 'staging host routing'
grep -q 'connection refused' "$work/caddy.log" || fail 'caddy error reason missing'
echo 'log retention ok'
