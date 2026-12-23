-- 자주 챙기는 짐을 직접 저장하고 고친다(S28 #451). 표는 V22_2가 만들었고, 관리에 필요한 열과 검사만 더한다
ALTER TABLE favorite_item
    ADD COLUMN version    BIGINT      NOT NULL DEFAULT 0,
    ADD COLUMN created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    ADD COLUMN updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    -- 같은 짐인지 가르는 값(FavoriteKey). 품목이 있으면 'c:<품목 ID>', 없으면 'n:<정규화한 이름>'
    ADD CONSTRAINT favorite_item_key_ck CHECK (
        CASE WHEN catalog_item_id IS NULL THEN identity_key LIKE 'n:%'
             ELSE identity_key = 'c:' || catalog_item_id END),
    ADD CONSTRAINT favorite_item_quantity_ck CHECK (quantity >= 1),
    ADD CONSTRAINT favorite_item_weight_ck CHECK (weight_g >= 0),
    ADD CONSTRAINT favorite_item_location_ck CHECK (location IN ('CABIN', 'CHECKED', 'ON_BODY'));
