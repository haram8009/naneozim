ALTER TABLE feedback
    DROP CONSTRAINT feedback_sync_status_ck,
    ADD CONSTRAINT feedback_sync_status_ck CHECK (
        (sync_status IN ('PENDING', 'ERASING') AND approved_summary IS NULL)
        OR (sync_status IN ('APPROVED', 'SENT')
            AND approved_summary IS NOT NULL
            AND approved_summary !~ '^[[:space:]]*($|[=+@-])'
            AND regexp_replace(approved_summary, '[[:space:]]+', '', 'g')
                <> regexp_replace(text, '[[:space:]]+', '', 'g'))
    );

-- 운영자의 뒤늦은 승인 SQL도 중지한 건을 전송 대상으로 되돌릴 수 없다.
CREATE FUNCTION prevent_feedback_reapproval() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '삭제 중인 의견은 전송 상태를 바꿀 수 없다';
END;
$$;

CREATE TRIGGER feedback_erasing_is_final
    BEFORE UPDATE OF sync_status ON feedback
    FOR EACH ROW WHEN (OLD.sync_status = 'ERASING' AND NEW.sync_status IS DISTINCT FROM 'ERASING')
    EXECUTE FUNCTION prevent_feedback_reapproval();
