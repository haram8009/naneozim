-- S25: 짐별 추가 조건, 무게 출처, 규칙마다의 조건 기준, 짐 추가의 재전송 보호.
-- 수치와 출처는 docs/plan/ai-carriage-sources.md 7장에서 확인한 것만 넣는다.

-- 기존 행과 이전 앱 서버가 만든 행의 출처는 소급하지 않는다(NULL = 모름)
ALTER TABLE item
    ADD COLUMN weight_source VARCHAR(20),
    ADD COLUMN conditions JSONB,
    ADD CONSTRAINT item_weight_source_ck CHECK (weight_source IN ('USER', 'CATALOG', 'AI')),
    ADD CONSTRAINT item_conditions_ck CHECK (jsonb_typeof(conditions) = 'object');
ALTER TABLE required_item_state
    ADD COLUMN weight_source VARCHAR(20),
    ADD COLUMN conditions JSONB,
    ADD CONSTRAINT required_item_state_weight_source_ck CHECK (weight_source IN ('USER', 'CATALOG', 'AI')),
    ADD CONSTRAINT required_item_state_conditions_ck CHECK (jsonb_typeof(conditions) = 'object');

-- 품목·노선의 규칙을 고칠 때마다 올린다. 미리 본 판정이 지금 규칙의 것인지 가른다
ALTER TABLE carriage_review
    ADD COLUMN rule_version INTEGER NOT NULL DEFAULT 1,
    ADD CONSTRAINT carriage_review_rule_version_ck CHECK (rule_version >= 1);

-- 규칙 하나에 붙는 조건의 기준. 한 규칙에 여러 개가 붙는다
CREATE TABLE carriage_rule_condition (
    id               BIGINT        GENERATED ALWAYS AS IDENTITY,
    carriage_rule_id BIGINT        NOT NULL,
    input            VARCHAR(20)   NOT NULL,
    -- 이 종류로 입력했을 때만 본다. NULL이면 늘 본다
    applies_to       VARCHAR(20),
    -- 넘으면 이 위치에 실을 수 없다
    max_value        NUMERIC(10, 2),
    -- 넘으면(max_value 이하) 항공사 승인이 필요해 확인 필요다
    review_over      NUMERIC(10, 2),
    -- 같은 total_key인 내 짐의 용량(ml) × 수량 합계 한도
    total_key        VARCHAR(30),
    max_total_ml     INTEGER,
    -- 출처끼리 달라 기준 안이어도 확인 필요로 남긴다
    always_review    BOOLEAN       NOT NULL DEFAULT false,
    note             VARCHAR(100)  NOT NULL,
    source_url       VARCHAR(500)  NOT NULL,
    effective_date   DATE          NOT NULL,
    CONSTRAINT carriage_rule_condition_pk PRIMARY KEY (id),
    CONSTRAINT carriage_rule_condition_rule_fk FOREIGN KEY (carriage_rule_id)
        REFERENCES carriage_rule (id) ON DELETE CASCADE,
    CONSTRAINT carriage_rule_condition_uk UNIQUE NULLS NOT DISTINCT (carriage_rule_id, input, applies_to),
    CONSTRAINT carriage_rule_condition_input_ck CHECK (
        input IN ('BATTERY_WH', 'CONTAINER_ML', 'BLADE_LENGTH_CM', 'TOOL_LENGTH_CM')),
    CONSTRAINT carriage_rule_condition_applies_ck CHECK (applies_to IN ('AEROSOL', 'DRIVER', 'OTHER')),
    CONSTRAINT carriage_rule_condition_limit_ck CHECK (max_value > 0 OR max_total_ml > 0),
    CONSTRAINT carriage_rule_condition_review_ck CHECK (review_over > 0 AND review_over < max_value),
    CONSTRAINT carriage_rule_condition_total_ck CHECK (
        (total_key IS NULL) = (max_total_ml IS NULL) AND (total_key IS NULL OR input = 'CONTAINER_ML'))
);

-- 규칙과 같은 문구·출처를 쓰는 기준
INSERT INTO carriage_rule_condition (carriage_rule_id, input, applies_to, max_value, review_over, note,
                                     source_url, effective_date)
SELECT r.id, l.input, l.applies_to, l.max_value, l.review_over, r.note, r.source_url, r.effective_date
FROM carriage_rule r
JOIN catalog_item c ON c.id = r.catalog_item_id
JOIN (VALUES
    ('보조배터리', 'BATTERY_WH',      NULL,     160, 100),
    ('가위',       'BLADE_LENGTH_CM', NULL,     6,   NULL),
    ('공구',       'BLADE_LENGTH_CM', 'DRIVER', 6,   NULL),
    ('공구',       'TOOL_LENGTH_CM',  'OTHER',  10,  NULL)
) AS l (item, input, applies_to, max_value, review_over) ON l.item = c.name
WHERE r.verdict = 'LIMITED' AND r.location IN ('CABIN', 'ON_BODY');

-- 국제선 액체류: 기내·몸에 지님은 용기마다 100ml. 1L 지퍼백은 봉투 크기라 합계로 세지 않는다
INSERT INTO carriage_rule_condition (carriage_rule_id, input, max_value, note, source_url, effective_date)
SELECT r.id, 'CONTAINER_ML', 100, r.note, r.source_url, r.effective_date
FROM carriage_rule r
JOIN catalog_item c ON c.id = r.catalog_item_id
WHERE r.volume_dependent AND r.route = 'INTERNATIONAL' AND c.name <> '손소독제';

-- 손소독제: 용기마다 500ml, 국제선 기내·몸에 지님은 용기마다 100ml에 합계 500ml. 출처끼리 달라 늘 확인 필요다
INSERT INTO carriage_rule_condition (carriage_rule_id, input, max_value, total_key, max_total_ml,
                                     always_review, note, source_url, effective_date)
SELECT r.id, 'CONTAINER_ML', CASE WHEN r.route IS NULL THEN 500 ELSE 100 END,
       CASE WHEN r.route IS NOT NULL THEN 'SANITIZER_CABIN' END,
       CASE WHEN r.route IS NOT NULL THEN 500 END, true, r.note, r.source_url, r.effective_date
FROM carriage_rule r
JOIN catalog_item c ON c.id = r.catalog_item_id
WHERE c.name = '손소독제';

-- 스프레이형 선크림·데오드란트: 위탁도 용기마다 500ml, 위치와 관계없이 1인 2L
INSERT INTO carriage_rule_condition (carriage_rule_id, input, applies_to, max_value, total_key, max_total_ml,
                                     note, source_url, effective_date)
SELECT r.id, 'CONTAINER_ML', 'AEROSOL', CASE WHEN r.location = 'CHECKED' THEN 500 END, 'AEROSOL', 2000,
       '스프레이는 용기마다 500ml 이하, 1인 합계 2L',
       'https://www.avsec365.or.kr/avsc/airsforbid/category.do', DATE '2026-12-23'
FROM carriage_rule r
JOIN catalog_item c ON c.id = r.catalog_item_id
WHERE c.name IN ('선크림', '데오드란트') AND r.route = 'INTERNATIONAL';

-- 짐 추가의 재전송 보호. 짐과 함께 커밋하므로 실패한 요청의 키는 남지 않는다
CREATE TABLE item_create_request (
    -- FK가 없다. 방을 정리할 때 앱이 지운다(ExpiredRecords)
    member_id       BIGINT      NOT NULL,
    -- 멤버 행은 탈퇴해도 남으므로 계정을 지울 때 함께 지운다. 이 표를 모르는 직전 앱에서도 지워진다
    user_id         BIGINT      NOT NULL,
    idempotency_key UUID        NOT NULL,
    request_hash    CHAR(64)    NOT NULL,
    -- 짐을 지운 뒤 다시 온 요청이 짐을 또 만들지 않게 FK 없이 번호만 남긴다
    item_id         BIGINT,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT item_create_request_pk PRIMARY KEY (member_id, idempotency_key),
    CONSTRAINT item_create_request_user_fk FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE
);
CREATE INDEX item_create_request_user_idx ON item_create_request (user_id);
