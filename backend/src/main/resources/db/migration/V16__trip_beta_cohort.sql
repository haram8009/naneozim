-- 여행방의 실제·모의 분류(베타 W2, #338). 이 변경 전에 만든 방은 미분류(NULL)로 두고 집계에서 뺀다.
-- 새 방은 애플리케이션이 만들 때 REAL이나 DEMO를 넣고 바꾸지 않는다.
ALTER TABLE trip
    ADD COLUMN beta_cohort VARCHAR(8),
    ADD CONSTRAINT trip_beta_cohort_ck CHECK (beta_cohort IN ('REAL', 'DEMO'));
