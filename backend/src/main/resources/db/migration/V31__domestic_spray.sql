-- 국내선 스프레이형 선크림·데오드란트(#657): 세 위치 모두 용기마다 500ml, 1인 합계 2L.
-- 스프레이가 아니거나 답하지 않으면 지금처럼 제한이 없다. 근거는 docs/plan/ai-carriage-sources.md 7·8장
INSERT INTO carriage_rule (catalog_item_id, route, location, verdict, volume_dependent, note, source_url,
                           effective_date, scope, manual_check_required)
SELECT c.id, 'DOMESTIC', l.location, 'ALLOWED', false, NULL,
       'https://www.avsec365.or.kr/avsc/airsforbid/list.do?searchCnd=KR&searchWrd=%EB%8D%B0%EC%98%A4%EB%93%9C%EB%9E%80%ED%8A%B8',
       DATE '2026-12-23', 'GENERAL', false
FROM catalog_item c
CROSS JOIN (VALUES ('CABIN'), ('ON_BODY'), ('CHECKED')) AS l (location)
WHERE c.name IN ('선크림', '데오드란트');

INSERT INTO carriage_rule_condition (carriage_rule_id, input, applies_to, max_value, total_key, max_total_ml,
                                     note, source_url, effective_date)
SELECT r.id, 'CONTAINER_ML', 'AEROSOL', 500, 'AEROSOL', 2000, '스프레이는 용기마다 500ml 이하, 1인 합계 2L',
       r.source_url, r.effective_date
FROM carriage_rule r
JOIN catalog_item c ON c.id = r.catalog_item_id
WHERE c.name IN ('선크림', '데오드란트') AND r.route = 'DOMESTIC';

UPDATE carriage_review v
SET status = 'RULED', reviewed_at = DATE '2026-12-23', review_due_at = DATE '2027-06-21',
    evidence = '규칙마다 적은 출처를 확인했다', rule_version = v.rule_version + 1
FROM catalog_item c
WHERE v.catalog_item_id = c.id AND c.name IN ('선크림', '데오드란트') AND v.route = 'DOMESTIC';
