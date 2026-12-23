-- 계정 삭제 때 전송 대기도 같은 행에서 사라진다.
ALTER TABLE feedback
    ADD COLUMN approved_summary VARCHAR(1000),
    DROP CONSTRAINT feedback_sync_status_ck,
    ADD CONSTRAINT feedback_sync_status_ck CHECK (
        (sync_status = 'PENDING' AND approved_summary IS NULL)
        OR (sync_status IN ('APPROVED', 'SENT')
            AND approved_summary IS NOT NULL
            AND approved_summary !~ '^[[:space:]]*($|[=+@-])'
            AND regexp_replace(approved_summary, '[[:space:]]+', '', 'g')
                <> regexp_replace(text, '[[:space:]]+', '', 'g'))
    );
