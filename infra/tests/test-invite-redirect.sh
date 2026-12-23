#!/bin/sh
# 저장소 루트에서 sh infra/tests/test-invite-redirect.sh. 외부 연결과 호스트 포트 없이 실행한다.
set -eu
cd "$(dirname "$0")/.."
root=$(pwd -W 2>/dev/null || pwd)
MSYS_NO_PATHCONV=1 docker run --rm --network none -i \
  -v "$root/host/caddy/invite-redirect.caddy:/tmp/invite-redirect.caddy:ro" \
  --entrypoint sh caddy:2-alpine -eu <<'CHECK'
cat >/tmp/Caddyfile <<'EOF'
{
  admin off
}
:8080 {
  import /tmp/invite-redirect.caddy https://new.example.test
  handle {
    respond 404
  }
}
EOF
caddy run --config /tmp/Caddyfile >/tmp/log 2>&1 &
pid=$!
trap 'kill "$pid" 2>/dev/null || true' EXIT
for i in $(seq 1 50); do
  if ! kill -0 "$pid" 2>/dev/null; then cat /tmp/log; exit 1; fi
  if nc -z 127.0.0.1 8080 2>/dev/null; then break; fi
  sleep 0.1
done
request() {
  printf '%s %s HTTP/1.1\r\nHost: old.example.test\r\nCookie: SESSION=fixture\r\nConnection: close\r\n\r\n' "$1" "$2" |
    nc -w 3 127.0.0.1 8080 | tr -d '\r' > /tmp/response
}
token=0123456789abcdefghijklmnopqrstuvwxyzABCDE-_
for method in GET HEAD; do
  request "$method" "/invites/$token?next=https://other.example.test&code=secret"
  grep -q '^HTTP/1.1 302 ' /tmp/response
  grep -Fxq "Location: https://new.example.test/invites/$token" /tmp/response
  grep -Fiqx 'Referrer-Policy: no-referrer' /tmp/response
  grep -Fiqx 'Cache-Control: no-store' /tmp/response
  if grep -Eiq 'secret|fixture|set-cookie|other.example' /tmp/response; then exit 1; fi
done
for path in /api/auth/kakao/callback?code=secret /invites/short "/invites/$token/name" "/invites/$token-"; do
  request GET "$path"
  grep -q '^HTTP/1.1 404 ' /tmp/response
done
request POST "/invites/$token"
grep -q '^HTTP/1.1 404 ' /tmp/response
echo 'Invite redirect checks passed.'
CHECK
