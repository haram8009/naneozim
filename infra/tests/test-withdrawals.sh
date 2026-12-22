#!/usr/bin/env bash
# 탈퇴한 시각과 계정 번호를 서버 파일로 옮기는지 본다 (#483). 합성 데이터만 쓴다.
set -euo pipefail
cd "$(dirname "$0")/../.."
tool=infra/deploy/withdrawals.py
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
fail() { echo "$*" >&2; exit 1; }

mkdir -p "$work/bin" "$work/state" "$work/logs"
export PATH="$work/bin:$PATH" LOGS="$work/logs"
state="$work/state"
file="$state/withdrawals.txt"
at() { python3 -c 'import datetime,sys; print((datetime.datetime.now(datetime.timezone.utc)-datetime.timedelta(days=float(sys.argv[1]))).strftime("%Y-%m-%dT%H:%M:%S.123456789Z"))' "$1"; }
line() { printf '%s 2026-01-01T00:00:00.000Z  INFO 1 --- [naneozim] [nio-8080-exec-1] c.n.withdrawal.application.Withdrawal     : 회원 탈퇴 userId=%s\n' "$1" "$2"; }
cat > "$work/bin/docker" <<'MOCK'
#!/usr/bin/env bash
case "$1" in
  ps)
    [[ ! ${FAIL_PS:-} ]] || exit 1
    [[ "$*" == *"label=com.docker.compose.project=naneozim "* && "$*" == *"label=com.docker.compose.service=backend"* ]] || exit 9
    ls "$LOGS" ;;
  logs)
    cat "$LOGS/${*: -1}"
    [[ ! ${FAIL_LOGS:-} ]] || { echo 'daemon error' >&2; exit 1; } ;;
esac
MOCK
chmod +x "$work/bin/docker"
keep() { python3 "$tool" "$state"; }
same() { diff -u <(printf '%s\n' "$@") "$file" || fail "unexpected record"; }
mode() { python3 -c 'import os,sys; print(oct(os.stat(sys.argv[1]).st_mode & 0o777))' "$1"; }

# 1. 첫 배포(컨테이너 없음)와 탈퇴 0건은 정상이다
keep
[[ ! -s $file ]] || fail 'record is not empty'
echo "$(at 1) 카카오 연결 해제 실패 status=401" > "$work/logs/old"
keep
[[ ! -s $file ]] || fail 'record is not empty'

# 2. 시각과 번호만, 소유자만 읽게 적는다
a=$(at 3); b=$(at 2); c=$(at 1); d=$(at 0)
{ line "$a" 12; echo "$a 이름 민지 kakao 987654321"; line "$b" 7; } >> "$work/logs/old"
(umask 022; keep)
same "$a 12" "$b 7"
[[ $(mode "$file") == 0o600 ]] || fail "mode $(mode "$file")"

# 3. 같은 줄은 한 번만 적고, 컨테이너가 바뀌어도 앞 기록과 시간순으로 합친다
line "$c" 30 >> "$work/logs/old"
keep; keep
same "$a 12" "$b 7" "$c 30"
rm "$work/logs/old"
line "$d" 5 > "$work/logs/new"
keep
same "$a 12" "$b 7" "$c 30" "$d 5"

# 4. 옮기지 못하면 실패를 알리고 앞 기록은 그대로다
cp "$file" "$work/before"
line "$d" 6 >> "$work/logs/new"
unchanged() { cmp -s "$file" "$work/before" || fail "$1 changed the record"; }
if FAIL_PS=1 keep 2>/dev/null; then fail 'container list failure ignored'; fi
unchanged 'list failure'
if FAIL_LOGS=1 keep 2>/dev/null; then fail 'log failure ignored'; fi
unchanged 'log failure'
echo "$d : 회원 탈퇴 userId=8 kakao=987654321" >> "$work/logs/new"
if keep 2> "$work/err"; then fail 'unknown log format ignored'; fi
unchanged 'unknown format'
if grep -q 987654321 "$work/err"; then fail 'log line leaked'; fi
line "$d" 6 > "$work/logs/new"
# 파일을 바꾸기 직전에 끊긴다
if python3 - "$tool" "$state" <<'PY' 2>/dev/null
import os, runpy, sys
def cut(*_): raise KeyboardInterrupt
os.replace = cut
sys.argv = sys.argv[1:]
runpy.run_path(sys.argv[0], run_name="__main__")
PY
then fail 'interruption did not happen'; fi
unchanged 'interruption'
echo 'broken' >> "$file"; cp "$file" "$work/before"
if keep 2>/dev/null; then fail 'broken record accepted'; fi
unchanged 'broken record'
sed '$d' "$work/before" > "$file"
keep
same "$a 12" "$b 7" "$c 30" "$d 5" "$d 6"

# 5. 로그 정리와 같이 29일이 지난 줄을 지운다
rm "$work/logs/new"
edge=$(at 28)
printf '%s\n' "$(at 40) 1" "$(at 29.5) 2" "$edge 3" > "$file"
{ line "$(at 35)" 4; } > "$work/logs/new"
keep
same "$edge 3"

# 6. 두 곳에서 동시에 돌아도 줄을 잃지 않는다
rm "$work/logs/new" "$file"
for i in 1 2 3 4 5 6 7 8; do
  mkdir "$work/logs$i"; line "$(at 1)" "$i" > "$work/logs$i/c"
  LOGS="$work/logs$i" keep &
done
wait
[[ $(cut -d' ' -f2 "$file" | sort | tr '\n' ' ') == '1 2 3 4 5 6 7 8 ' ]] || fail 'concurrent runs lost a line'
echo 'withdrawal records ok'
