#!/usr/bin/env bash
# 정적 파일은 앞단 Nginx를 거쳐도 압축되고 API 응답은 압축되지 않는지 본다.
set -euo pipefail
cd "$(dirname "$0")/../.."
work=$(mktemp -d)
name="naneozim-gziptest-$$"
cleanup() {
  docker rm -f "$name-edge" "$name-front" "$name-back" >/dev/null 2>&1 || true
  docker network rm "$name" >/dev/null 2>&1 || true
  rm -rf -- "$work"
}
trap cleanup EXIT
fail() { echo "$*" >&2; docker logs "$name-edge" >&2 || true; docker logs "$name-front" >&2 || true; exit 1; }

mkdir -p "$work/html/assets" "$work/api/api"
fill() { python3 -c 'import sys; print(sys.argv[1] * 300)' "$1"; }
fill 'body{color:red}' > "$work/html/assets/a.css"
fill 'console.log(1);' > "$work/html/assets/a.js"
fill 'binary-font' > "$work/html/assets/a.woff2"
fill '<p>__ORIGIN__</p>' > "$work/html/index.html"
fill '{"a":1}' > "$work/api/api/data.json"
{ echo 'load_module modules/ngx_http_js_module.so;'; docker run --rm nginx:1.29-alpine cat /etc/nginx/nginx.conf; } > "$work/nginx.conf"
printf 'server { listen 8080; root /srv; }\n' > "$work/back.conf"
chmod -R a+rX "$work"

docker network create "$name" >/dev/null
docker run -d --network "$name" --network-alias backend --name "$name-back" \
  -v "$work/back.conf:/etc/nginx/conf.d/default.conf:ro" -v "$work/api:/srv:ro" nginx:1.29-alpine >/dev/null
docker run -d --network "$name" --network-alias frontend --name "$name-front" \
  -v "$work/nginx.conf:/etc/nginx/nginx.conf:ro" -v "$PWD/frontend/nginx.conf:/etc/nginx/conf.d/default.conf:ro" \
  -v "$PWD/frontend/nginx/invite-og.js:/etc/nginx/njs/invite-og.js:ro" -v "$work/html:/usr/share/nginx/html:ro" \
  nginx:1.29-alpine >/dev/null
docker run -d --network "$name" --name "$name-edge" --tmpfs /var/log/naneozim -p 127.0.0.1::80 \
  -v "$PWD/infra/nginx/default.conf:/etc/nginx/conf.d/default.conf:ro" nginx:1.29-alpine >/dev/null
url="http://$(docker port "$name-edge" 80 | head -1)" || fail 'edge did not start'
for _ in $(seq 1 20); do curl -fs -m 3 -o /dev/null "$url/" && break; sleep 0.5; done

encoding() { curl -fs -m 5 -D - -o /dev/null "$@" | tr -d '\r' | sed -n 's/^[Cc]ontent-[Ee]ncoding: //p'; }
for path in / /trips/abc /assets/a.css /assets/a.js; do
  [[ $(encoding -H 'Accept-Encoding: gzip' "$url$path") == gzip ]] || fail "not compressed: $path"
  # 압축을 풀면 압축하지 않은 응답과 같다
  curl -fs -m 5 --compressed "$url$path" > "$work/gz"
  curl -fs -m 5 "$url$path" > "$work/plain"
  cmp -s "$work/gz" "$work/plain" || fail "content differs: $path"
  [[ -z $(encoding "$url$path") ]] || fail "compressed without Accept-Encoding: $path"
done
if grep -q __ORIGIN__ "$work/plain"; then fail 'origin placeholder'; fi
curl -fs -m 5 --compressed "$url/" | grep -q "http://127.0.0.1" || fail 'link preview origin missing'
curl -fs -m 5 -D - -o /dev/null -H 'Accept-Encoding: gzip' "$url/assets/a.css" | grep -qi '^vary: accept-encoding' || fail 'Vary missing'
for path in /api/data.json /assets/a.woff2; do
  [[ -z $(encoding -H 'Accept-Encoding: gzip' "$url$path") ]] || fail "should not be compressed: $path"
done
echo 'compression ok'
