-- privacy-beta.md 삭제 요청 4~5단계. 한 단계씩 별도 트랜잭션으로 실행한다.
--   psql "$DB" -v ON_ERROR_STOP=1 --single-transaction \
--     -c "set local naneozim.user_id = '<내부 계정 ID>'" \
--     -c "set local naneozim.feedback_id = '<의견 ID>'" \
--     -c "set local naneozim.step = 'stop'" \
--     -c "set local naneozim.dry_run = 'off'" \
--     -f backend/ops/erase-feedback.sql
-- 각 단계에서 먼저 dry_run 줄을 빼고 실행해 되돌림을 확인한다.
-- stop 커밋 후 시간 초과된 쓰기까지 종료를 확인해야 erase로 바꾸고 아래 옵션을 추가할 수 있다.
--     -c "set local naneozim.writes_finished = 'on'"
-- erase 커밋 뒤 시트의 고정 행은 내용만 비운다. 검증은 SheetExportTest에서 한다.
DO $$
DECLARE
  owner_id bigint := current_setting('naneozim.user_id')::bigint;
  target bigint := current_setting('naneozim.feedback_id')::bigint;
  step text := current_setting('naneozim.step');
  dry_run boolean := coalesce(nullif(current_setting('naneozim.dry_run', true), ''), 'on')::boolean;
  finished boolean := coalesce(nullif(current_setting('naneozim.writes_finished', true), ''), 'off')::boolean;
  state text;
BEGIN
  -- 제출·탈퇴와 같은 순서로 잠그고 SheetExport의 쓰기 트랜잭션이 끝나기를 기다린다.
  PERFORM 1 FROM app_user WHERE id = owner_id FOR UPDATE;
  SELECT sync_status INTO state FROM feedback WHERE id = target AND user_id = owner_id FOR UPDATE;
  IF NOT FOUND THEN
    RAISE EXCEPTION '삭제 대상 불일치';
  END IF;

  IF step = 'stop' THEN
    UPDATE feedback SET sync_status = 'ERASING', approved_summary = NULL WHERE id = target;
  ELSIF step = 'erase' THEN
    IF state <> 'ERASING' THEN
      RAISE EXCEPTION '전송 중지 필요';
    END IF;
    IF NOT finished THEN
      RAISE EXCEPTION '외부 쓰기 종료 확인 필요';
    END IF;
    INSERT INTO erased_feedback_key (user_id, key_hash, feedback_id)
      SELECT user_id, sha256(int8send(user_id) || uuid_send(idempotency_key)), id
      FROM feedback WHERE id = target;
    DELETE FROM feedback WHERE id = target;
  ELSE
    RAISE EXCEPTION '단계는 stop 또는 erase만 허용한다';
  END IF;

  IF dry_run THEN
    RAISE EXCEPTION '확인만 했다. 바꾼 것은 모두 되돌렸다';
  END IF;
END;
$$;
