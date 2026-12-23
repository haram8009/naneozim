-- R03: 검토 전에는 기존 경고의 적용 범위를 일반 규칙으로 간주하지 않는다.
ALTER TABLE carriage_rule
    ADD COLUMN scope VARCHAR(20) NOT NULL DEFAULT 'UNKNOWN',
    ADD COLUMN manual_check_required BOOLEAN NOT NULL DEFAULT true,
    ADD CONSTRAINT carriage_rule_scope_ck CHECK (scope IN ('GENERAL', 'CARRIER_ONLY', 'UNKNOWN'));

CREATE TABLE carriage_review (
    catalog_item_id BIGINT NOT NULL,
    route VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'UNREVIEWED',
    reviewed_at DATE,
    review_due_at DATE,
    evidence TEXT,
    CONSTRAINT carriage_review_pk PRIMARY KEY (catalog_item_id, route),
    CONSTRAINT carriage_review_item_fk FOREIGN KEY (catalog_item_id) REFERENCES catalog_item (id),
    CONSTRAINT carriage_review_route_ck CHECK (route IN ('DOMESTIC', 'INTERNATIONAL')),
    CONSTRAINT carriage_review_status_ck CHECK (status IN ('UNREVIEWED', 'EXEMPT', 'RULED')),
    CONSTRAINT carriage_review_dates_ck CHECK (review_due_at >= reviewed_at),
    CONSTRAINT carriage_review_evidence_ck CHECK (
        status = 'UNREVIEWED' OR (
            reviewed_at IS NOT NULL AND review_due_at IS NOT NULL
            AND evidence IS NOT NULL AND evidence ~ '[^[:space:]]'
        )
    )
);

-- 실제 검토 결과는 R07에서 반영한다.
INSERT INTO carriage_review (catalog_item_id, route)
SELECT c.id, r.route
FROM catalog_item c
CROSS JOIN (VALUES ('DOMESTIC'), ('INTERNATIONAL')) AS r(route);
