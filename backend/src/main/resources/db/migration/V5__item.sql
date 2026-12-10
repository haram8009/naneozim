-- 짐(data-model 짐). 분류와 관계없이 한 테이블이고 분류마다 쓰는 컬럼은 CHECK로 강제한다(ADR 0006)
CREATE SEQUENCE item_seq START WITH 1 INCREMENT BY 50;

CREATE TABLE item (
    id                 BIGINT      NOT NULL DEFAULT nextval('item_seq'),
    trip_id            BIGINT      NOT NULL,
    category           VARCHAR(20) NOT NULL,
    name               VARCHAR(20) NOT NULL,
    catalog_item_id    BIGINT,
    -- 개인 짐의 주인
    owner_member_id    BIGINT,
    -- 공용 짐의 담당자. NULL이면 미정
    assignee_member_id BIGINT,
    -- 아래 값은 공용·개인 짐만. 필수 짐은 멤버마다 required_item_state에 둔다
    quantity           INTEGER,
    weight_g           INTEGER,
    weight_estimated   BOOLEAN,
    -- NULL이면 위험 품목의 위치 미선택
    location           VARCHAR(20),
    visible            BOOLEAN,
    needs_purchase     BOOLEAN,
    checked            BOOLEAN,
    version            BIGINT      NOT NULL,
    created_at         TIMESTAMPTZ NOT NULL,
    updated_at         TIMESTAMPTZ NOT NULL,
    CONSTRAINT item_pk PRIMARY KEY (id),
    CONSTRAINT item_trip_fk FOREIGN KEY (trip_id) REFERENCES trip (id),
    CONSTRAINT item_catalog_item_fk FOREIGN KEY (catalog_item_id) REFERENCES catalog_item (id),
    -- 주인과 담당자는 그 방의 멤버여야 한다
    CONSTRAINT item_owner_fk FOREIGN KEY (owner_member_id, trip_id) REFERENCES member (id, trip_id),
    CONSTRAINT item_assignee_fk FOREIGN KEY (assignee_member_id, trip_id) REFERENCES member (id, trip_id),
    -- required_item_state가 같은 방의 필수 짐만 가리키게 한다
    CONSTRAINT item_id_trip_category_uk UNIQUE (id, trip_id, category),
    CONSTRAINT item_name_ck CHECK (name <> '' AND name = btrim(name)),
    CONSTRAINT item_quantity_ck CHECK (quantity >= 1),
    CONSTRAINT item_weight_ck CHECK (weight_g >= 0),
    CONSTRAINT item_weight_estimated_ck CHECK (NOT (weight_estimated AND weight_g IS NULL)),
    CONSTRAINT item_location_ck CHECK (location IN ('CABIN', 'CHECKED', 'ON_BODY')),
    CONSTRAINT item_category_ck CHECK (
        (category = 'SHARED'
            AND owner_member_id IS NULL
            AND quantity IS NOT NULL AND weight_estimated IS NOT NULL AND checked IS NOT NULL
            AND (location IS NULL OR location IN ('CABIN', 'CHECKED'))
            AND visible IS NULL AND needs_purchase IS NOT NULL)
        OR (category = 'REQUIRED'
            AND owner_member_id IS NULL AND assignee_member_id IS NULL
            AND quantity IS NULL AND weight_g IS NULL AND weight_estimated IS NULL AND location IS NULL
            AND visible IS NULL AND needs_purchase IS NULL AND checked IS NULL)
        OR (category = 'PERSONAL'
            AND owner_member_id IS NOT NULL AND assignee_member_id IS NULL
            AND quantity IS NOT NULL AND weight_estimated IS NOT NULL AND checked IS NOT NULL
            AND visible IS NOT NULL AND needs_purchase IS NULL)
    )
);

CREATE INDEX item_trip_category_idx ON item (trip_id, category);
CREATE INDEX item_owner_idx ON item (owner_member_id);
CREATE INDEX item_assignee_idx ON item (assignee_member_id);

-- 필수 짐의 멤버별 값(ADR 0001). 행은 필수 짐 추가와 멤버 참여 때 INSERT … ON CONFLICT DO NOTHING으로만 생긴다
CREATE TABLE required_item_state (
    item_id          BIGINT      NOT NULL,
    member_id        BIGINT      NOT NULL,
    -- 짐과 멤버가 같은 방인지 FK로 확인하려고 둔다
    trip_id          BIGINT      NOT NULL,
    -- 필수 짐만 가리키게 하는 FK용. 늘 'REQUIRED'
    item_category    VARCHAR(20) NOT NULL DEFAULT 'REQUIRED',
    quantity         INTEGER     NOT NULL,
    weight_g         INTEGER,
    weight_estimated BOOLEAN     NOT NULL,
    location         VARCHAR(20),
    checked          BOOLEAN     NOT NULL DEFAULT false,
    updated_at       TIMESTAMPTZ NOT NULL,
    CONSTRAINT required_item_state_pk PRIMARY KEY (item_id, member_id),
    -- 짐을 지우면 함께 지운다. 값이 남아 있으면 필수 짐의 분류를 바꿀 수 없다
    CONSTRAINT required_item_state_item_fk FOREIGN KEY (item_id, trip_id, item_category)
        REFERENCES item (id, trip_id, category) ON DELETE CASCADE,
    -- 값 행의 멤버는 그 짐의 방 멤버여야 한다
    CONSTRAINT required_item_state_member_fk FOREIGN KEY (member_id, trip_id) REFERENCES member (id, trip_id),
    CONSTRAINT required_item_state_category_ck CHECK (item_category = 'REQUIRED'),
    CONSTRAINT required_item_state_quantity_ck CHECK (quantity >= 1),
    CONSTRAINT required_item_state_weight_ck CHECK (weight_g >= 0),
    CONSTRAINT required_item_state_weight_estimated_ck CHECK (NOT (weight_estimated AND weight_g IS NULL)),
    CONSTRAINT required_item_state_location_ck CHECK (location IN ('CABIN', 'CHECKED', 'ON_BODY'))
);

CREATE INDEX required_item_state_member_idx ON required_item_state (member_id);
