-- 탈퇴한 멤버(#469, docs/plan/withdrawal.md). 계정을 지워도 지출과 정산이 가리키는 멤버 행은 남긴다.
-- 기존 행은 바뀌지 않는다. UNIQUE (trip_id, user_id)는 NULL끼리 겹쳐도 되어 한 방에서 여러 명이 탈퇴할 수 있다
ALTER TABLE member
    ALTER COLUMN user_id DROP NOT NULL,
    ADD COLUMN withdrawn_at TIMESTAMPTZ,
    ADD CONSTRAINT member_withdrawn_ck CHECK (
        (user_id IS NULL) = (withdrawn_at IS NOT NULL)
        AND (withdrawn_at IS NULL OR left_at IS NOT NULL));
