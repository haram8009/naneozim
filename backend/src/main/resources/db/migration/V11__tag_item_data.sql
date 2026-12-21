-- 태그 → 품목표와 새 품목(AI 짐 추천 설계 7장 '태그 → 품목표', 작업표 T09). 12/21에 검토한 표 그대로다(log 12/21 태그 기준과 품목표)

-- 새 품목. 예상 무게는 1개(신발은 1켤레) 기준의 어림값이고 반입 규칙은 없다
INSERT INTO catalog_item (name, default_weight_g) VALUES
    ('핫팩', 50), ('방수팩', 30), ('아쿠아슈즈', 300), ('스카프', 100);

-- 품목 이름 자신과 다른 이름. 정규화한 모양(NFC, 공백 없음, 영문 소문자)으로 쓴다(V4와 같다)
INSERT INTO catalog_alias (alias, catalog_item_id)
SELECT a.alias, c.id
FROM (VALUES
    ('핫팩', '핫팩'), ('손난로', '핫팩'), ('붙이는핫팩', '핫팩'), ('주머니난로', '핫팩'),
    ('방수팩', '방수팩'), ('방수케이스', '방수팩'), ('방수파우치', '방수팩'), ('휴대폰방수팩', '방수팩'),
    ('핸드폰방수팩', '방수팩'),
    ('아쿠아슈즈', '아쿠아슈즈'), ('워터슈즈', '아쿠아슈즈'), ('물놀이신발', '아쿠아슈즈'),
    ('아쿠아신발', '아쿠아슈즈'),
    ('스카프', '스카프'), ('숄', '스카프'), ('스톨', '스카프')
) AS a (alias, item_name)
JOIN catalog_item c ON c.name = a.item_name;

-- 태그 → 품목. route NULL은 국내·국제 모두, 수량은 기본 + 박당 × 박 수. sort_order는 설계 표의 위에서 아래,
-- 왼쪽(공용)에서 오른쪽(개인) 순서로 보이는 순서에만 쓴다. 필수 추천은 없다
INSERT INTO tag_item (tag, route, catalog_item_id, category, base_quantity, per_night_quantity, sort_order,
                      reviewed_at)
SELECT t.tag, t.route, c.id, t.category, t.base_quantity, t.per_night_quantity, t.sort_order, DATE '2026-12-21'
FROM (VALUES
    ('HOT',         NULL,            'PERSONAL', '반바지',          1, 0, 10),
    ('HOT',         NULL,            'PERSONAL', '샌들',            1, 0, 20),
    ('HOT',         NULL,            'PERSONAL', '휴대용 선풍기',   1, 0, 30),
    ('COLD',        NULL,            'PERSONAL', '패딩',            1, 0, 40),
    ('COLD',        NULL,            'PERSONAL', '목도리',          1, 0, 50),
    ('COLD',        NULL,            'PERSONAL', '장갑',            1, 0, 60),
    ('COLD',        NULL,            'PERSONAL', '핫팩',            1, 1, 70),
    ('RAINY',       NULL,            'PERSONAL', '우비',            1, 0, 80),
    ('RAINY',       NULL,            'PERSONAL', '슬리퍼',          1, 0, 90),
    ('TEMP_GAP',    NULL,            'PERSONAL', '겉옷',            1, 0, 100),
    ('STRONG_SUN',  NULL,            'PERSONAL', '모자',            1, 0, 110),
    ('STRONG_SUN',  NULL,            'PERSONAL', '선글라스',        1, 0, 120),
    ('DRY',         NULL,            'PERSONAL', '립밤',            1, 0, 130),
    ('DRY',         NULL,            'PERSONAL', '핸드크림',        1, 0, 140),
    ('DRY',         NULL,            'PERSONAL', '마스크팩',        0, 1, 150),
    ('MOSQUITO',    NULL,            'SHARED',   '모기 기피제',     1, 0, 160),
    ('DUST',        NULL,            'PERSONAL', '마스크',          1, 1, 170),
    ('TAP_WATER',   NULL,            'SHARED',   '손소독제',        1, 0, 180),
    ('LONG_FLIGHT', 'INTERNATIONAL', 'PERSONAL', '목베개',          1, 0, 190),
    ('LONG_FLIGHT', 'INTERNATIONAL', 'PERSONAL', '안대',            1, 0, 200),
    ('DRESS_CODE',  NULL,            'PERSONAL', '스카프',          1, 0, 210),
    ('WATER',       NULL,            'SHARED',   '돗자리',          1, 0, 220),
    ('WATER',       NULL,            'PERSONAL', '수영복',          1, 0, 230),
    ('WATER',       NULL,            'PERSONAL', '래시가드',        1, 0, 240),
    ('WATER',       NULL,            'PERSONAL', '아쿠아슈즈',      1, 0, 250),
    ('WATER',       NULL,            'PERSONAL', '방수팩',          1, 0, 260),
    ('HIKING',      NULL,            'PERSONAL', '운동화',          1, 0, 270),
    ('HIKING',      NULL,            'PERSONAL', '보조 가방',       1, 0, 280),
    ('WALKING',     NULL,            'PERSONAL', '운동화',          1, 0, 290),
    ('SHOPPING',    NULL,            'PERSONAL', '장바구니',        1, 0, 300),
    ('SHOPPING',    NULL,            'PERSONAL', '보조 가방',       1, 0, 310),
    ('THEME_PARK',  NULL,            'PERSONAL', '우비',            1, 0, 320),
    ('SNOW_SPORT',  NULL,            'PERSONAL', '장갑',            1, 0, 330),
    ('SNOW_SPORT',  NULL,            'PERSONAL', '목도리',          1, 0, 340),
    ('SNOW_SPORT',  NULL,            'PERSONAL', '핫팩',            1, 1, 350),
    ('CAMPING',     'DOMESTIC',      'SHARED',   '휴대용 버너',     1, 0, 360),
    ('CAMPING',     'DOMESTIC',      'SHARED',   '부탄가스',        1, 0, 370),
    ('CAMPING',     NULL,            'SHARED',   '돗자리',          1, 0, 380),
    ('CAMPING',     NULL,            'SHARED',   '손전등',          1, 0, 390),
    ('CAMPING',     NULL,            'PERSONAL', '담요',            1, 0, 400),
    ('DRIVE',       'INTERNATIONAL', 'PERSONAL', '국제운전면허증',  1, 0, 410)
) AS t (tag, route, category, item_name, base_quantity, per_night_quantity, sort_order)
JOIN catalog_item c ON c.name = t.item_name;

-- 이름이 사전에 없으면 JOIN이 행을 조용히 빠뜨린다. 표의 41행이 모두 들어갔는지 확인한다
DO $$
BEGIN
    IF (SELECT count(*) FROM tag_item) <> 41 THEN
        RAISE EXCEPTION 'tag_item은 41행이어야 한다';
    END IF;
END
$$;
