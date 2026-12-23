-- R04 대조표와 R07 재확인 결과. V9의 공통 규칙만 갱신한다.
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
  AND c.name IN ('보조배터리', '전자담배', '라이터', '부탄가스', '공구', '가위', '칼', '샴푸', '선크림', '손소독제');

INSERT INTO carriage_rule (catalog_item_id, route, location, verdict, volume_dependent,
                           note, source_url, effective_date, scope, manual_check_required)
SELECT c.id, r.route, r.location, r.verdict, r.volume_dependent,
       r.note, r.source_url, r.effective_date, r.scope, r.manual_check_required
FROM carriage_rule r
JOIN catalog_item shampoo ON shampoo.id = r.catalog_item_id
CROSS JOIN catalog_item c
WHERE shampoo.name = '샴푸' AND r.route = 'INTERNATIONAL' AND c.name IN ('세면도구', '스킨케어');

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
  AND c.name IN ('보조배터리', '전자담배', '라이터', '부탄가스', '공구', '가위', '칼', '샴푸', '선크림', '손소독제', '세면도구', '스킨케어');
