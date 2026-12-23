-- R07: 품목 104개의 국내·국제 반입 검토 결과. 근거와 판단은 docs/plan/ai-carriage-sources.md, 확인일은 2026-12-23이다.

-- V9의 규칙 10개: 모두 공통 기준으로 확인했다. 항공사 한 곳의 안내나 열리지 않는 주소는 공통 출처로 바꾼다
UPDATE carriage_rule r
SET scope = 'GENERAL', manual_check_required = false, effective_date = DATE '2026-12-23'
FROM catalog_item c
WHERE r.catalog_item_id = c.id AND r.route IS NULL AND r.effective_date = DATE '2026-12-12'
  AND c.name IN ('보조배터리', '전자담배', '라이터', '부탄가스', '공구', '가위', '칼', '샴푸', '선크림', '손소독제');

UPDATE carriage_rule r SET source_url = s.source_url
FROM (VALUES
    ('보조배터리', 'https://www.korea.kr/news/policyNewsView.do?newsId=148962298'),
    ('전자담배', 'https://www.avsec365.or.kr/avsc/airsforbid/list.do?searchCnd=KR&searchWrd=%EC%A0%84%EC%9E%90%EB%8B%B4%EB%B0%B0'),
    ('라이터', 'https://www.airport.kr/ap_ko/1014/subview.do'),
    ('부탄가스', 'https://www.avsec365.or.kr/avsc/airsforbid/category.do'),
    ('공구', 'https://www.avsec365.or.kr/avsc/airsforbid/categoryCabin.do'),
    ('가위', 'https://www.avsec365.or.kr/avsc/airsforbid/categoryCabin.do'),
    ('칼', 'https://www.airport.kr/ap_ko/906/subview.do'),
    ('샴푸', 'https://www.airport.kr/ap_ko/906/subview.do'),
    ('선크림', 'https://www.airport.kr/ap_ko/906/subview.do'),
    ('손소독제', 'https://www.avsec365.or.kr/avsc/airsforbid/list.do?searchCnd=KR&searchWrd=%EC%86%90%EC%86%8C%EB%8F%85%EC%A0%9C')
) AS s (item, source_url)
JOIN catalog_item c ON c.name = s.item
WHERE r.catalog_item_id = c.id;

UPDATE carriage_rule r SET note = '1인 2개, 160Wh 이하. 100Wh 초과는 항공사 승인 필요. 기내에서 충전·사용 금지'
FROM catalog_item c
WHERE r.catalog_item_id = c.id AND c.name = '보조배터리' AND r.location <> 'CHECKED';

UPDATE carriage_rule r SET note = '총길이 10cm 이하, 드라이버는 날 6cm 이하만'
FROM catalog_item c
WHERE r.catalog_item_id = c.id AND c.name = '공구' AND r.location <> 'CHECKED';

-- 액체류 제한은 국제선만이다
UPDATE carriage_rule r SET route = 'INTERNATIONAL'
FROM catalog_item c
WHERE r.catalog_item_id = c.id AND c.name IN ('샴푸', '선크림');

-- 손소독제: 용기마다 500ml 이하, 국제선 기내만 100ml 이하
UPDATE carriage_rule r SET verdict = 'LIMITED', volume_dependent = true, note = '용기마다 500ml 이하'
FROM catalog_item c
WHERE r.catalog_item_id = c.id AND c.name = '손소독제';

INSERT INTO carriage_rule (catalog_item_id, route, location, verdict, volume_dependent, note, source_url,
                           effective_date, scope, manual_check_required)
SELECT c.id, r.route, r.location, r.verdict, r.volume_dependent, r.note, r.source_url, DATE '2026-12-23',
       'GENERAL', r.manual
FROM (
    -- 국제선 액체류
    SELECT i.item, 'INTERNATIONAL' AS route, l.location, l.verdict, l.volume_dependent, l.note,
           'https://www.airport.kr/ap_ko/906/subview.do' AS source_url, false AS manual
    FROM (VALUES ('세면도구'), ('치약'), ('린스'), ('바디워시'), ('클렌징폼'), ('스킨케어'), ('화장품 파우치'),
                 ('렌즈 세척액'), ('립밤'), ('데오드란트'), ('핸드크림'), ('마스크팩'), ('세탁 세제'), ('생수')) AS i (item)
    CROSS JOIN (VALUES
        ('CABIN',   'LIMITED', true,  '용기마다 100ml 이하, 1L 지퍼백 1개'),
        ('ON_BODY', 'LIMITED', true,  '용기마다 100ml 이하, 1L 지퍼백 1개'),
        ('CHECKED', 'ALLOWED', false, NULL)) AS l (location, verdict, volume_dependent, note)
    UNION ALL
    SELECT '컵라면', 'INTERNATIONAL', l.location, l.verdict, false, l.note,
           'https://www.avsec365.or.kr/avsc/airsforbid/list.do?searchCnd=KR&searchWrd=%EC%BB%B5%EB%9D%BC%EB%A9%B4', false
    FROM (VALUES
        ('CABIN',   'LIMITED', '액상 스프는 용기마다 100ml 이하, 1L 지퍼백 1개'),
        ('ON_BODY', 'LIMITED', '액상 스프는 용기마다 100ml 이하, 1L 지퍼백 1개'),
        ('CHECKED', 'ALLOWED', NULL)) AS l (location, verdict, note)
    UNION ALL
    SELECT '손소독제', 'INTERNATIONAL', l.location, 'LIMITED', true, '용기마다 100ml 이하, 1인 합계 500ml',
           'https://www.avsec365.or.kr/avsc/airsforbid/list.do?searchCnd=KR&searchWrd=%EC%86%90%EC%86%8C%EB%8F%85%EC%A0%9C', false
    FROM (VALUES ('CABIN'), ('ON_BODY')) AS l (location)
    UNION ALL
    -- 종류에 따라 갈려 사람이 직접 봐야 하는 품목
    SELECT m.item, NULL, l.location, 'LIMITED', false, m.note, m.source_url, true
    FROM (VALUES
        ('고데기', '유선만 가능해요. 배터리 일체형(무선)은 기내·위탁 모두 금지',
         'https://www.avsec365.or.kr/avsc/airsforbid/list.do?searchCnd=KR&searchWrd=%EA%B3%A0%EB%8D%B0%EA%B8%B0'),
        ('휴대용 버너', '연료가 없는 버너만 가능해요. 부탄가스는 실을 수 없어요',
         'https://www.avsec365.or.kr/avsc/airsforbid/list.do?searchCnd=KR&searchWrd=%EB%B2%84%EB%84%88'),
        ('핫팩', '연료를 쓰는 손난로는 기내·위탁 모두 금지예요. 흔들거나 붙이는 핫팩은 항공사에 확인하세요',
         'https://www.avsec365.or.kr/avsc/airsforbid/list.do?searchCnd=KR&searchWrd=%EC%86%90%EB%82%9C%EB%A1%9C'),
        ('모기 기피제', '몸에 뿌리는 기피제만 가능해요. 용기마다 위탁 500ml, 기내 100ml 이하',
         'https://www.airport.kr/ap_ko/1014/subview.do')) AS m (item, note, source_url)
    CROSS JOIN (VALUES ('CABIN'), ('ON_BODY'), ('CHECKED')) AS l (location)
) AS r
JOIN catalog_item c ON c.name = r.item;

-- 규칙이 있는 노선은 규칙 적용
UPDATE carriage_review v
SET status = 'RULED', reviewed_at = DATE '2026-12-23', review_due_at = DATE '2027-06-21',
    evidence = '규칙마다 적은 출처를 확인했다'
WHERE EXISTS (SELECT 1 FROM carriage_rule r
              WHERE r.catalog_item_id = v.catalog_item_id AND (r.route IS NULL OR r.route = v.route));

-- 규칙이 없는 노선은 근거가 있는 품목만 검사 제외. 이름을 모두 적어, 나중에 더한 품목이 검토 없이 빠지지 않게 한다
UPDATE carriage_review v
SET status = 'EXEMPT', reviewed_at = DATE '2026-12-23', review_due_at = DATE '2027-06-21', evidence = e.evidence
FROM (VALUES
    ('국내선은 액체류 제한이 없다(인천국제공항 제한물품, 항공보안365)',
     ARRAY['샴푸', '선크림', '세면도구', '치약', '린스', '바디워시', '클렌징폼', '스킨케어', '화장품 파우치', '렌즈 세척액',
           '립밤', '데오드란트', '핸드크림', '마스크팩', '세탁 세제', '생수', '컵라면']),
    ('100Wh 이하 리튬이온 배터리가 든 기기는 객실·위탁 모두 가능(항공보안365)',
     ARRAY['이어폰', '헤드폰', '카메라', '노트북', '태블릿', '전자책', '포켓 와이파이', '휴대용 선풍기', '손전등']),
    ('품목 검색에서 객실·위탁 모두 가능(항공보안365)',
     ARRAY['면도기', '손톱깎이', '셀카봉', '목베개', '물티슈', '휴대폰 충전기', '상비약']),
    ('객실·위탁 금지물품 전체 목록에 없다(항공보안365)',
     ARRAY['상의', '하의', '속옷', '양말', '잠옷', '겉옷', '패딩', '후드티', '반바지', '청바지', '원피스', '수영복', '래시가드',
           '모자', '운동화', '슬리퍼', '샌들', '목도리', '장갑', '선글라스', '벨트', '칫솔', '빗', '헤어드라이어', '수건',
           '콘택트렌즈', '안경', '생리용품', '멀티 어댑터', '멀티탭', '노트북 충전기', '유심', '여권', '신분증', '지갑',
           '국제운전면허증', '밴드', '휴지', '마스크', '지퍼백', '우산', '우비', '안대', '귀마개', '텀블러', '장바구니',
           '보조 가방', '자물쇠', '옷걸이', '담요', '과자', '돗자리', '책', '필기구', '수첩', '보드게임', '방수팩',
           '아쿠아슈즈', '스카프'])
) AS e (evidence, items)
JOIN catalog_item c ON c.name = ANY (e.items)
WHERE v.catalog_item_id = c.id AND v.status = 'UNREVIEWED';

-- 기준이 최근에 바뀌었고 기술기준 개정이 진행 중인 배터리 품목은 먼저 다시 본다
UPDATE carriage_review v SET review_due_at = DATE '2027-03-21'
FROM catalog_item c
WHERE v.catalog_item_id = c.id AND c.name IN ('보조배터리', '전자담배', '고데기');
