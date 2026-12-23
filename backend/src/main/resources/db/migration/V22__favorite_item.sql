-- 자주 챙기는 짐(S28 #451). 계정에 저장하는 기본값이고 여행방의 짐(item)과 이어지지 않는다
CREATE SEQUENCE favorite_item_seq;

CREATE TABLE favorite_item (
    id               BIGINT      NOT NULL DEFAULT nextval('favorite_item_seq'),
    user_id          BIGINT      NOT NULL,
    name             VARCHAR(20) NOT NULL,
    catalog_item_id  BIGINT,
    -- 같은 짐인지 가르는 값(FavoriteKey). 품목이 있으면 'C:<품목 ID>', 없으면 'N:<정규화한 이름>'
    identity_key     TEXT        NOT NULL,
    quantity         INTEGER     NOT NULL,
    weight_g         INTEGER,
    weight_estimated BOOLEAN     NOT NULL,
    -- NULL이면 기본 위치를 정하지 않음
    location         VARCHAR(20),
    version          BIGINT      NOT NULL DEFAULT 0,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT favorite_item_pk PRIMARY KEY (id),
    -- 계정이 지워지면(회원 탈퇴, 보관 정리) 함께 지운다
    CONSTRAINT favorite_item_user_fk FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT favorite_item_catalog_item_fk FOREIGN KEY (catalog_item_id) REFERENCES catalog_item (id),
    CONSTRAINT favorite_item_user_key_uk UNIQUE (user_id, identity_key),
    CONSTRAINT favorite_item_key_ck CHECK (
        CASE WHEN catalog_item_id IS NULL THEN identity_key LIKE 'N:_%'
             ELSE identity_key = 'C:' || catalog_item_id END),
    CONSTRAINT favorite_item_name_ck CHECK (name <> '' AND name = btrim(name)),
    CONSTRAINT favorite_item_quantity_ck CHECK (quantity >= 1),
    CONSTRAINT favorite_item_weight_ck CHECK (weight_g >= 0),
    CONSTRAINT favorite_item_weight_estimated_ck CHECK (NOT (weight_estimated AND weight_g IS NULL)),
    CONSTRAINT favorite_item_location_ck CHECK (location IN ('CABIN', 'CHECKED', 'ON_BODY'))
);
