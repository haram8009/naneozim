-- V35의 여행지 태그를 넣기 전에 허용 목록과 추천 품목을 함께 확장한다.
CREATE OR REPLACE FUNCTION packing_tags() RETURNS VARCHAR(20)[]
    LANGUAGE sql IMMUTABLE
    RETURN ARRAY[
        'HOT', 'COLD', 'RAINY', 'TEMP_GAP', 'STRONG_SUN', 'DRY',
        'MOSQUITO', 'DUST', 'TAP_WATER', 'LONG_FLIGHT', 'DRESS_CODE',
        'URBAN_TRANSIT', 'COASTAL', 'ISLAND_HOPPING', 'HIGHLAND', 'DESERT',
        'WATER', 'HIKING', 'WALKING', 'SHOPPING', 'THEME_PARK', 'SNOW_SPORT', 'CAMPING', 'DRIVE'
    ]::VARCHAR(20)[];

INSERT INTO tag_item (tag, route, catalog_item_id, category, base_quantity, per_night_quantity, sort_order, reviewed_at)
SELECT r.tag, NULL, c.id, 'PERSONAL', 1, 0, r.sort_order, DATE '2026-12-23'
FROM (VALUES
    ('URBAN_TRANSIT', '보조 가방', 420),
    ('URBAN_TRANSIT', '운동화', 430),
    ('URBAN_TRANSIT', '텀블러', 440),
    ('URBAN_TRANSIT', '밴드', 450),
    ('COASTAL', '선글라스', 460),
    ('COASTAL', '모자', 470),
    ('COASTAL', '카메라', 480),
    ('COASTAL', '립밤', 490),
    ('ISLAND_HOPPING', '방수팩', 500),
    ('ISLAND_HOPPING', '수건', 510),
    ('ISLAND_HOPPING', '슬리퍼', 520),
    ('ISLAND_HOPPING', '보조 가방', 530),
    ('HIGHLAND', '겉옷', 540),
    ('HIGHLAND', '운동화', 550),
    ('HIGHLAND', '텀블러', 560),
    ('HIGHLAND', '립밤', 570),
    ('HIGHLAND', '선글라스', 580),
    ('DESERT', '스카프', 590),
    ('DESERT', '모자', 600),
    ('DESERT', '선글라스', 610),
    ('DESERT', '립밤', 620),
    ('DESERT', '텀블러', 630)
) AS r(tag, item_name, sort_order)
JOIN catalog_item c ON c.name = r.item_name;

-- 품목명이 잘못되어 JOIN에서 빠지면 일부만 적재하지 않는다.
DO $$
BEGIN
    IF (SELECT count(*) FROM tag_item
        WHERE tag IN ('URBAN_TRANSIT', 'COASTAL', 'ISLAND_HOPPING', 'HIGHLAND', 'DESERT')) <> 22 THEN
        RAISE EXCEPTION '지역 태그 추천 품목은 22행이어야 한다';
    END IF;
END
$$;
