-- R04 대조표와 R07 재확인 결과. V9의 공통 규칙만 갱신한다.
-- 운영에서 직접 관리한 품목은 기존 규칙과 검토 상태를 함께 유지한다.
CREATE TEMP TABLE custom_carriage_item ON COMMIT DROP AS
WITH seed(item, location, verdict, max_quantity, volume_dependent, note, source_url) AS (
    VALUES
    ('보조배터리', 'CABIN',   'LIMITED',   2,    false, '1인 2개, 160Wh 이하. 기내에서 충전·사용 금지', 'https://www.jejuair.net/ko/customerServiceCenter/noticeDetail.do?billboardNo=0000000704'),
    ('보조배터리', 'ON_BODY', 'LIMITED',   2,    false, '1인 2개, 160Wh 이하. 기내에서 충전·사용 금지', 'https://www.jejuair.net/ko/customerServiceCenter/noticeDetail.do?billboardNo=0000000704'),
    ('보조배터리', 'CHECKED', 'FORBIDDEN', NULL, false, '위탁 수하물에 넣을 수 없어요', 'https://www.jejuair.net/ko/customerServiceCenter/noticeDetail.do?billboardNo=0000000704'),
    ('전자담배',   'CABIN',   'LIMITED',   NULL, false, '기내에서 충전·사용 금지', 'https://www.koreanair.com/ot/ko/airport/baggage/restricted-items/checked'),
    ('전자담배',   'ON_BODY', 'LIMITED',   NULL, false, '기내에서 충전·사용 금지', 'https://www.koreanair.com/ot/ko/airport/baggage/restricted-items/checked'),
    ('전자담배',   'CHECKED', 'FORBIDDEN', NULL, false, '위탁 수하물에 넣을 수 없어요', 'https://www.koreanair.com/ot/ko/airport/baggage/restricted-items/checked'),
    ('라이터',     'CABIN',   'LIMITED',   1,    false, '1인 1개. 토치·플라즈마 라이터는 금지', 'https://www.koreanair.com/ot/ko/airport/baggage/restricted-items/checked'),
    ('라이터',     'ON_BODY', 'LIMITED',   1,    false, '1인 1개. 토치·플라즈마 라이터는 금지', 'https://www.koreanair.com/ot/ko/airport/baggage/restricted-items/checked'),
    ('라이터',     'CHECKED', 'FORBIDDEN', NULL, false, '위탁 수하물에 넣을 수 없어요', 'https://www.koreanair.com/ot/ko/airport/baggage/restricted-items/checked'),
    ('부탄가스',   'CABIN',   'FORBIDDEN', NULL, false, '인화성 가스라 실을 수 없어요', 'https://www.airpremia.com/kr/ko/support/baggage/prohibition'),
    ('부탄가스',   'ON_BODY', 'FORBIDDEN', NULL, false, '인화성 가스라 실을 수 없어요', 'https://www.airpremia.com/kr/ko/support/baggage/prohibition'),
    ('부탄가스',   'CHECKED', 'FORBIDDEN', NULL, false, '인화성 가스라 실을 수 없어요', 'https://www.airpremia.com/kr/ko/support/baggage/prohibition'),
    ('샴푸',       'CABIN',   'LIMITED',   NULL, true,  '용기마다 100ml 이하, 1L 지퍼백 1개', 'https://www.airport.kr/ap_ko/1014/subview.do'),
    ('샴푸',       'ON_BODY', 'LIMITED',   NULL, true,  '용기마다 100ml 이하, 1L 지퍼백 1개', 'https://www.airport.kr/ap_ko/1014/subview.do'),
    ('샴푸',       'CHECKED', 'ALLOWED',   NULL, false, NULL, 'https://www.airport.kr/ap_ko/1014/subview.do'),
    ('선크림',     'CABIN',   'LIMITED',   NULL, true,  '용기마다 100ml 이하, 1L 지퍼백 1개', 'https://www.airport.kr/ap_ko/1014/subview.do'),
    ('선크림',     'ON_BODY', 'LIMITED',   NULL, true,  '용기마다 100ml 이하, 1L 지퍼백 1개', 'https://www.airport.kr/ap_ko/1014/subview.do'),
    ('선크림',     'CHECKED', 'ALLOWED',   NULL, false, NULL, 'https://www.airport.kr/ap_ko/1014/subview.do'),
    ('손소독제',   'CABIN',   'LIMITED',   NULL, true,  '용기마다 100ml 이하, 1L 지퍼백 1개', 'https://www.airport.kr/ap_ko/1014/subview.do'),
    ('손소독제',   'ON_BODY', 'LIMITED',   NULL, true,  '용기마다 100ml 이하, 1L 지퍼백 1개', 'https://www.airport.kr/ap_ko/1014/subview.do'),
    ('손소독제',   'CHECKED', 'ALLOWED',   NULL, false, NULL, 'https://www.airport.kr/ap_ko/1014/subview.do'),
    ('공구',       'CABIN',   'LIMITED',   NULL, false, '총길이 10cm 이하만', 'https://airsecure.co.kr/sub/sub09_03.php'),
    ('공구',       'ON_BODY', 'LIMITED',   NULL, false, '총길이 10cm 이하만', 'https://airsecure.co.kr/sub/sub09_03.php'),
    ('공구',       'CHECKED', 'ALLOWED',   NULL, false, NULL, 'https://airsecure.co.kr/sub/sub09_03.php'),
    ('가위',       'CABIN',   'LIMITED',   NULL, false, '날 길이 6cm 이하만', 'https://airsecure.co.kr/sub/sub09_03.php'),
    ('가위',       'ON_BODY', 'LIMITED',   NULL, false, '날 길이 6cm 이하만', 'https://airsecure.co.kr/sub/sub09_03.php'),
    ('가위',       'CHECKED', 'ALLOWED',   NULL, false, NULL, 'https://airsecure.co.kr/sub/sub09_03.php'),
    ('칼',         'CABIN',   'FORBIDDEN', NULL, false, '위탁 수하물로 보내야 해요', 'https://airsecure.co.kr/sub/sub09_03.php'),
    ('칼',         'ON_BODY', 'FORBIDDEN', NULL, false, '위탁 수하물로 보내야 해요', 'https://airsecure.co.kr/sub/sub09_03.php'),
    ('칼',         'CHECKED', 'ALLOWED',   NULL, false, NULL, 'https://airsecure.co.kr/sub/sub09_03.php')
)
SELECT c.id AS catalog_item_id FROM catalog_item c
LEFT JOIN carriage_rule r ON r.catalog_item_id = c.id
LEFT JOIN seed s ON s.item = c.name AND s.location = r.location
WHERE c.name IN (SELECT item FROM seed) OR c.name IN ('세면도구', '스킨케어')
GROUP BY c.id, c.name
HAVING count(r.id) <> CASE WHEN c.name IN ('세면도구', '스킨케어') THEN 0 ELSE 3 END
    OR bool_or(r.id IS NOT NULL AND (
        r.route IS NOT NULL OR r.effective_date <> DATE '2026-12-12'
        OR r.scope <> 'UNKNOWN' OR NOT r.manual_check_required
        OR (r.verdict, r.max_quantity, r.volume_dependent, r.note, r.source_url)
           IS DISTINCT FROM (s.verdict, s.max_quantity, s.volume_dependent, s.note, s.source_url)))
UNION
SELECT catalog_item_id FROM carriage_review
WHERE status <> 'UNREVIEWED' OR reviewed_at IS NOT NULL OR evidence IS NOT NULL;

UPDATE carriage_rule r
SET route = CASE WHEN c.name IN ('샴푸', '선크림') THEN 'INTERNATIONAL' END,
    scope = CASE WHEN c.name = '손소독제' THEN 'UNKNOWN' ELSE 'GENERAL' END,
    manual_check_required = c.name = '손소독제',
    note = CASE
        WHEN c.name = '손소독제' AND r.location <> 'CHECKED' THEN '국제선은 용기마다 100ml 이하, 1L 지퍼백 1개. 성분별 반입 가능 여부는 항공사에 확인하세요'
        WHEN c.name = '손소독제' THEN '성분과 용량에 따라 반입이 달라져요. 항공사에 확인하세요'
        WHEN r.location = 'CHECKED' THEN r.note
        WHEN c.name = '보조배터리' THEN '1인 2개, 160Wh 이하. 100Wh 초과는 항공사 승인 필요. 기내 충전·사용 금지'
        WHEN c.name = '공구' THEN '드라이버는 손잡이를 뺀 금속부 6cm 이하, 렌치·스패너는 총길이 10cm 이하'
        ELSE r.note END,
    source_url = CASE
        WHEN c.name IN ('라이터', '전자담배') THEN 'https://www.avsec365.or.kr/avsc/commonPage.do?cntNo=1050'
        WHEN c.name = '부탄가스' THEN 'https://www.avsec365.or.kr/avsc/airsforbid/category.do'
        WHEN c.name IN ('공구', '가위') THEN 'https://www.avsec365.or.kr/avsc/airsforbid/categoryCabin.do'
        ELSE 'https://www.airport.kr/ap_ko/906/subview.do' END,
    effective_date = DATE '2026-12-23'
FROM catalog_item c
WHERE c.id = r.catalog_item_id AND r.route IS NULL
  AND c.id NOT IN (SELECT catalog_item_id FROM custom_carriage_item)
  AND c.name IN ('보조배터리', '전자담배', '라이터', '부탄가스', '공구', '가위', '칼', '샴푸', '선크림', '손소독제');

INSERT INTO carriage_rule (catalog_item_id, route, location, verdict, volume_dependent,
                           note, source_url, effective_date, scope, manual_check_required)
SELECT c.id, 'INTERNATIONAL', l.location,
       CASE WHEN l.location = 'CHECKED' THEN 'ALLOWED' ELSE 'LIMITED' END,
       l.location <> 'CHECKED',
       CASE WHEN l.location <> 'CHECKED' THEN '용기마다 100ml 이하, 1L 지퍼백 1개' END,
       'https://www.airport.kr/ap_ko/906/subview.do', DATE '2026-12-23', 'GENERAL', false
FROM catalog_item c CROSS JOIN (VALUES ('CABIN'), ('ON_BODY'), ('CHECKED')) l(location)
WHERE c.name IN ('세면도구', '스킨케어')
  AND c.id NOT IN (SELECT catalog_item_id FROM custom_carriage_item);

-- 근거가 없는 기본 품목은 V21의 UNREVIEWED 상태를 유지한다.
UPDATE carriage_review v
SET status = CASE
        WHEN c.name = '손소독제' THEN 'UNREVIEWED'
        WHEN c.name IN ('샴푸', '선크림', '세면도구', '스킨케어') AND v.route = 'DOMESTIC' THEN 'EXEMPT'
        ELSE 'RULED' END,
    reviewed_at = DATE '2026-12-23',
    review_due_at = CASE WHEN c.name IN ('보조배터리', '전자담배') THEN DATE '2027-03-21'
                         WHEN c.name <> '손소독제' THEN DATE '2027-06-21' END,
    evidence = CASE
        WHEN c.name = '손소독제' THEN 'R04 S1·S2·S6 인화성 물질과 항공사별 허용 기준이 엇갈려 R08 전 재확인'
        WHEN c.name IN ('샴푸', '선크림', '세면도구', '스킨케어') THEN 'R04 S1·S2 일반 액체의 100ml 제한은 국제선에만 적용'
        WHEN c.name = '보조배터리' THEN 'R04 S1·S7 및 제주항공 2026-04-20 시행 공지. 100Wh 초과 시 승인 필요'
        ELSE 'docs/plan/ai-carriage-sources.md 2장 품목별 공통 기준과 위치별 규칙 출처' END
FROM catalog_item c
WHERE c.id = v.catalog_item_id AND is_restricted_item(c.id)
  AND c.id NOT IN (SELECT catalog_item_id FROM custom_carriage_item)
  AND c.name IN ('보조배터리', '전자담배', '라이터', '부탄가스', '공구', '가위', '칼', '샴푸', '선크림', '손소독제', '세면도구', '스킨케어');
