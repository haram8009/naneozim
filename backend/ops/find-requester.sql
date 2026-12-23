-- 삭제 요청의 본인 확인(privacy-beta.md 본인 확인). 회신 메일로 보낸 6자리 확인 번호를 방장 이름에 적은 방을
-- 요청자가 만들면, 그 방의 방장과 같은 계정이 요청한 방에서 어느 멤버인지 찾는다.
-- 숫자만 대조하고, 3일 안에 만들었고 멤버가 요청자 혼자인 방만 인정한다. 방장이 남의 이름을 번호로
-- 고치고 방을 넘긴 뒤 자기 행을 지워 달라고 할 수 있어, 방장이 그 방을 만든 사람인지도 본다(만들 때 함께 참여한다). 여행지는 AI로 전송되므로 번호를 적게 하지 않는다(#692).
--
--   psql "$DB" -v ON_ERROR_STOP=1 --single-transaction \
--     -c "set local naneozim.check_code = '<확인 번호>'" \
--     -c "set local naneozim.trip_public_id = '<요청한 방 주소의 12자 ID>'" \
--     -f backend/ops/find-requester.sql
--
-- 서로 다른 member_id가 꼭 하나일 때만 erase-member.sql로 처리한다(요청자가 확인 방을 두 번 만들면 같은 member_id가
-- 두 행 나온다). 없거나 서로 다른 member_id가 둘 이상이면 처리하지 않고, 계정이 있는지도 알리지 않는다.
-- 결과와 관계없이 확인 번호는 사건마다 한 번만 쓰고 버린다. 그래서 남은 방으로 다시 통과할 수 없다.
-- 나온 check_trip(요청자가 만든 확인용 방)은 erase-trip.sql로 지운다. 다른 계정이 같은 번호로 만든 방은
-- 요청과 관계없는 사람의 방이라 지우지 않는다.
-- 검증: ErasureScriptsTest
SELECT m.id                  AS member_id,
       m.left_at IS NOT NULL AS left,
       c.public_id           AS check_trip
  FROM trip c
  JOIN member h ON h.id = c.host_member_id
  JOIN member m ON m.user_id = h.user_id
  JOIN trip t   ON t.id = m.trip_id
 WHERE regexp_replace(h.name, '[^0-9]', '', 'g')
         = regexp_replace(current_setting('naneozim.check_code'), '[^0-9]', '', 'g')
   AND regexp_replace(current_setting('naneozim.check_code'), '[^0-9]', '', 'g') <> ''
   AND c.created_at > now() - interval '3 days'
   AND h.joined_at < c.created_at + interval '2 seconds'
   AND (SELECT count(*) FROM member cm WHERE cm.trip_id = c.id) = 1
   AND t.public_id = current_setting('naneozim.trip_public_id')
   AND c.id <> t.id;
