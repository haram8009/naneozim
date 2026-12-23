-- 다른 물건을 가리키던 별칭을 고친다(#643, docs/plan/ai-alias-audit.md 1장).
-- 이미 저장한 짐과 자주 챙기는 짐의 품목(catalog_item_id, 'c:' 키)은 바꾸지 않는다.

-- 수영모: 수영복에서 떼어 새 품목으로 둔다. 예상 무게는 1개 기준의 어림값이다
INSERT INTO catalog_item (name, default_weight_g) VALUES ('수영모', 50);

UPDATE catalog_alias a SET catalog_item_id = c.id
FROM catalog_item c
WHERE a.alias = '수영모' AND c.name = '수영모';

INSERT INTO carriage_review (catalog_item_id, route, status, reviewed_at, review_due_at, evidence)
SELECT c.id, r.route, 'EXEMPT', DATE '2026-12-23', DATE '2027-06-21',
       '객실·위탁 금지물품 전체 목록에 없다(항공보안365)'
FROM catalog_item c
CROSS JOIN (VALUES ('DOMESTIC'), ('INTERNATIONAL')) AS r (route)
WHERE c.name = '수영모';

-- 이름 키는 새 품목으로 옮긴다(data-model.md 자주 챙기는 짐). 새 품목이라 겹치는 'c:' 행은 없다
UPDATE favorite_item f SET identity_key = favorite_key(c.id, f.name), catalog_item_id = c.id
FROM catalog_item c
WHERE f.identity_key = 'n:수영모' AND c.name = '수영모';

UPDATE recommendation_exclusion e SET identity_key = favorite_key(c.id, e.name)
FROM catalog_item c
WHERE e.identity_key = 'n:수영모' AND c.name = '수영모';

-- 랜턴: 가스 랜턴일 수 있어 검사 제외인 손전등으로 보지 않는다. 맞는 품목이 없으면 '확인 필요'다
DELETE FROM catalog_alias WHERE alias = '랜턴';
