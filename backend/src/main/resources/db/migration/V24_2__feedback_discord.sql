-- 운영자가 P0로 판정한 의견만 알린다. 계정 삭제 시 대기 상태도 함께 지운다.
ALTER TABLE feedback ADD COLUMN p0_alert VARCHAR(7)
    CHECK (p0_alert IN ('PENDING', 'SENT'));

CREATE INDEX feedback_pending_p0 ON feedback (id) WHERE p0_alert = 'PENDING';

-- 집계에 사용한 의견 ID나 건수는 보관하지 않는다.
CREATE TABLE feedback_daily_report (
    day_kst DATE PRIMARY KEY
);
