#!/usr/bin/env bash
# 백업을 되살린 DB가 계정 번호를 다시 쓰지 않는지 본다 (#483). 합성 데이터만 쓴다.
# 지운 결과가 회원 탈퇴 API와 같은지는 backend의 ReapplyWithdrawalsTest가 본다.
set -euo pipefail
cd "$(dirname "$0")/../.."
name="naneozim-reapply-$$"
trap 'docker rm -f "$name" >/dev/null 2>&1 || true' EXIT
fail() { echo "$*" >&2; exit 1; }
docker run -d --name "$name" -e POSTGRES_PASSWORD=synthetic postgres:17-alpine >/dev/null
sql() { docker exec -i "$name" psql -qAt -h 127.0.0.1 -U postgres -v ON_ERROR_STOP=1 "$@"; }
# 초기화 중인 임시 서버는 TCP를 열지 않는다
for _ in $(seq 60); do sql -c 'select 1' >/dev/null 2>&1 && break; sleep 1; done
for file in $(find backend/src/main/resources/db/migration -name 'V*.sql' | sed -E 's/.*V([0-9_]+)__.*/\1 &/' | sort -k1,1V | cut -d' ' -f2); do
  sql -1 < "$file" >/dev/null # Flyway처럼 파일 하나를 한 트랜잭션으로
done
join() { sql -c "insert into app_user (kakao_user_id, created_at) values ($1, now()) returning id"; }
dump() { docker exec "$name" pg_dump -Fc -U postgres -f "/tmp/$1" postgres; }
# README의 순서: 되살리고, 백업 뒤에 탈퇴한 번호를 다시 지운다
restore() {
  docker exec "$name" pg_restore --clean --if-exists --exit-on-error -U postgres -d postgres "/tmp/$1"
  sql -v user_ids="$2" < infra/reapply-withdrawals.sql >/dev/null
}
exists() { sql -c "select count(*) from app_user where id = $1"; }

first=$(join 1001)
dump a
lost=$(join 1002)      # a를 되살리면 사라지는 계정
dump b
restore a '{}'
reused=$(join 1003)    # a를 되살린 뒤 가입했다
(( reused > lost )) || fail "restored DB reused id $lost: $reused"
sleep 2
restore a "{$reused}"  # 같은 백업을 또 되살려도 다시 쓰지 않는다
again=$(join 1004)
(( again > reused )) || fail "second restore reused id $reused: $again"
# 버려진 갈래의 백업 b를 되살려도, 그 뒤 다른 사람이 탈퇴한 번호로 기존 계정을 지우지 않는다
restore b "{$reused,$again}"
[[ $(exists "$first") == 1 && $(exists "$lost") == 1 ]] || fail 'another account was deleted'
# 백업 뒤에 탈퇴한 계정은 지운다
restore b "{$lost}"
[[ $(exists "$first") == 1 && $(exists "$lost") == 0 ]] || fail 'withdrawn account remains'
echo 'reapply after restore ok'
