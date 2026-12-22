-- 삭제 요청: 여행방 하나를 딸린 기록까지 지운다(privacy-beta.md 삭제 요청 처리 순서 5단계).
-- 방장이 요청한 방 전체 삭제와, 본인 확인에 쓴 방을 지울 때 쓴다. 지우는 순서는 매일 도는
-- 정리(retention.application.ExpiredTrips)와 같다.
--
--   psql "$DB" -v ON_ERROR_STOP=1 --single-transaction \
--     -c "set local naneozim.trip_public_id = '<방 주소의 12자 ID>'" \
--     -c "set local naneozim.dry_run = 'off'" \
--     -f backend/ops/erase-trip.sql
--
-- 기본은 건수만 보이고 되돌린다. 먼저 dry_run 줄을 빼고 돌려 건수를 보고, 예상과 같으면 그 줄을 넣어 다시 돌린다.
-- 검증: ErasureScriptsTest
DO $$
DECLARE
  wanted    text    := current_setting('naneozim.trip_public_id');
  dry_run   boolean := coalesce(nullif(current_setting('naneozim.dry_run', true), ''), 'on')::boolean;
  target    bigint;
  n_members int;
  n_items   int;
  n_expenses int;
BEGIN
  -- 쓰기 잠금 순서의 처음(trip)을 잡는다. 새 멤버·짐·지출은 이 잠금을 기다린다
  SELECT t.id INTO target FROM trip t WHERE t.public_id = wanted FOR UPDATE;
  IF NOT FOUND THEN
    RAISE EXCEPTION '방 %이(가) 없다', wanted;
  END IF;

  UPDATE trip t SET host_member_id = NULL WHERE t.id = target;
  DELETE FROM expense e WHERE e.trip_id = target;
  GET DIAGNOSTICS n_expenses = ROW_COUNT;
  DELETE FROM item i WHERE i.trip_id = target;
  GET DIAGNOSTICS n_items = ROW_COUNT;
  DELETE FROM member_baggage b WHERE b.member_id IN (SELECT m.id FROM member m WHERE m.trip_id = target);
  DELETE FROM trip_recommendation r WHERE r.trip_id = target;
  DELETE FROM invite v WHERE v.trip_id = target;
  DELETE FROM member m WHERE m.trip_id = target;
  GET DIAGNOSTICS n_members = ROW_COUNT;
  DELETE FROM trip t WHERE t.id = target;

  RAISE NOTICE '멤버 %, 짐 %, 지출 %을(를) 지웠다', n_members, n_items, n_expenses;
  IF dry_run THEN
    RAISE EXCEPTION '확인만 했다. 바꾼 것은 모두 되돌렸다';
  END IF;
END
$$;
