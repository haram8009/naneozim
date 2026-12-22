-- 삭제 요청의 본인 확인(privacy-beta.md 본인 확인). 회신 메일로 보낸 확인 번호를 여행지로 적은 방을
-- 요청자가 만들면, 그 방의 방장과 같은 계정이 요청한 방에서 어느 멤버인지 찾는다.
-- 3일 안에 만든 방만 본다. 결과가 없으면 계정이 맞지 않는 것이므로 처리하지 않고, 계정이 있는지도 알리지 않는다.
--
--   psql "$DB" -v ON_ERROR_STOP=1 --single-transaction \
--     -c "set local naneozim.check_code = '<확인 번호를 적은 여행지>'" \
--     -c "set local naneozim.trip_public_id = '<요청한 방 주소의 12자 ID>'" \
--     -f backend/ops/find-requester.sql
--
-- member_id는 erase-member.sql에, check_trip은 확인이 끝난 뒤 erase-trip.sql에 넣는다.
-- 검증: ErasureScriptsTest
SELECT m.id                  AS member_id,
       m.left_at IS NOT NULL AS left,
       c.public_id           AS check_trip
  FROM trip c
  JOIN member h ON h.id = c.host_member_id
  JOIN member m ON m.user_id = h.user_id
  JOIN trip t   ON t.id = m.trip_id
 WHERE c.destination = current_setting('naneozim.check_code')
   AND c.created_at > now() - interval '3 days'
   AND t.public_id = current_setting('naneozim.trip_public_id')
   AND c.id <> t.id;
