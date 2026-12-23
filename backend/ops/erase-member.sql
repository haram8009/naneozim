-- 삭제 요청: 한 방에서 나간 멤버 한 명의 기록을 지운다(privacy-beta.md 삭제 요청 처리 순서 5단계).
-- 방장 넘기기와 방 닫기는 앱의 나가기가 하므로, 요청자가 앱에서 그 방을 먼저 나가야 한다.
-- 개인 짐, 필수 짐 상태, 수하물을 지우고 담당을 비운다. 지출은 다른 멤버의 정산이 달라지지 않게
-- 금액과 멤버 행을 남기고 이름을 '나간 멤버'로 바꾸고 활동 시각을 비운다. 아무 표도 가리키지 않는 멤버는 행도 지운다.
--
--   psql "$DB" -v ON_ERROR_STOP=1 --single-transaction \
--     -c "set local naneozim.member_id = '<멤버 ID>'" \
--     -c "set local naneozim.dry_run = 'off'" \
--     -f backend/ops/erase-member.sql
--
-- 기본은 건수만 보이고 되돌린다. 먼저 dry_run 줄을 빼고 돌려 건수를 보고, 예상과 같으면 그 줄을 넣어 다시 돌린다.
-- 검증: ErasureScriptsTest
DO $$
DECLARE
  target  bigint  := current_setting('naneozim.member_id')::bigint;
  dry_run boolean := coalesce(nullif(current_setting('naneozim.dry_run', true), ''), 'on')::boolean;
  room    bigint;
  n_items int;
  n_states int;
  n_baggage int;
  n_assigned int;
  kept boolean;
BEGIN
  SELECT m.trip_id INTO room FROM member m WHERE m.id = target;
  IF NOT FOUND THEN
    RAISE EXCEPTION '멤버 %이(가) 없다', target;
  END IF;

  -- 쓰기 잠금 순서(trip → member → item → expense)를 지킨다. 잠근 뒤에 나갔는지 다시 본다
  PERFORM 1 FROM trip t WHERE t.id = room FOR UPDATE;
  PERFORM 1 FROM member m WHERE m.id = target AND m.left_at IS NOT NULL FOR UPDATE;
  IF NOT FOUND THEN
    RAISE EXCEPTION '멤버 %은(는) 방에서 나가지 않은 멤버다. 앱에서 먼저 나가야 한다', target;
  END IF;

  DELETE FROM required_item_state s WHERE s.member_id = target;
  GET DIAGNOSTICS n_states = ROW_COUNT;
  DELETE FROM item i WHERE i.category = 'PERSONAL' AND i.owner_member_id = target;
  GET DIAGNOSTICS n_items = ROW_COUNT;
  -- 나가기가 이미 비우지만, 남아 있으면 화면이 낡은 값을 고치지 않게 version도 올린다
  UPDATE item i SET assignee_member_id = NULL, version = i.version + 1
   WHERE i.assignee_member_id = target;
  GET DIAGNOSTICS n_assigned = ROW_COUNT;
  -- 추천 기능 배포 전 DB와 배포 후 DB 양쪽에서 동작해야 한다.
  IF to_regclass('item_recommendation') IS NOT NULL THEN
    DELETE FROM item_recommendation WHERE member_id = target;
  END IF;
  -- 짐 추가의 재전송 기록. V27 전의 DB에는 표가 없다
  IF to_regclass('item_create_request') IS NOT NULL THEN
    DELETE FROM item_create_request WHERE member_id = target;
  END IF;
  -- 여행방 만들기의 재전송 기록. 계정에 딸려 있어 이 방의 것만 지운다. V37 전의 DB에는 표가 없다
  IF to_regclass('trip_create_request') IS NOT NULL THEN
    DELETE FROM trip_create_request r
     USING member m
     WHERE m.id = target AND r.user_id = m.user_id AND r.trip_id = room;
  END IF;
  -- 미리보기와 적용은 별도로 배포한다. 정산 때문에 멤버 행이 남아도 분배 기록은 지운다.
  IF to_regclass('distribution_preview') IS NOT NULL THEN
    DELETE FROM distribution_preview WHERE member_id = target;
    DELETE FROM distribution_requests WHERE member_id = target;
  END IF;
  IF to_regclass('distribution_receipt') IS NOT NULL THEN
    DELETE FROM distribution_receipt WHERE member_id = target;
  END IF;
  DELETE FROM member_baggage b WHERE b.member_id = target;
  GET DIAGNOSTICS n_baggage = ROW_COUNT;

  kept := EXISTS (SELECT 1 FROM trip t WHERE t.host_member_id = target)
       OR EXISTS (SELECT 1 FROM expense e
                   WHERE e.payer_member_id = target OR e.registered_by_member_id = target)
       OR EXISTS (SELECT 1 FROM expense_share s WHERE s.member_id = target);
  IF kept THEN
    -- 언제 방을 쓰고 확정했는지도 남기지 않는다. joined_at은 비울 수 없어 나간 시각과 같게 둔다.
    -- 마지막으로 쓴 날(정리 기준)은 left_at이 그대로라 바뀌지 않는다
    UPDATE member m
       SET name = '나간 멤버', joined_at = m.left_at, last_opened_at = NULL, confirmed_at = NULL,
           initial_items_chosen_at = NULL
     WHERE m.id = target;
  ELSE
    DELETE FROM member m WHERE m.id = target;
  END IF;

  RAISE NOTICE '개인 짐 %, 필수 짐 상태 %, 수하물 %, 담당 해제 %, 멤버 행 %',
    n_items, n_states, n_baggage, n_assigned, CASE WHEN kept THEN '이름만 바꿈' ELSE '지움' END;
  IF dry_run THEN
    RAISE EXCEPTION '확인만 했다. 바꾼 것은 모두 되돌렸다';
  END IF;
END
$$;
