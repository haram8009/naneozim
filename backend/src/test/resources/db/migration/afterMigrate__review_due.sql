-- 테스트 DB에서만 재검토일을 미룬다. 실제 재검토일이 지나면 판정이 '확인 필요'로 바뀌어 관계없는 CI까지 실패한다.
-- 실제 날짜는 CarriageReviewMigrationTest가 다른 스키마에서 확인한다.
DO $$
BEGIN
    IF current_schema() = 'public' AND to_regclass('carriage_review') IS NOT NULL THEN
        UPDATE carriage_review SET review_due_at = DATE '2999-12-31' WHERE review_due_at IS NOT NULL;
    END IF;
END $$;
