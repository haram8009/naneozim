-- 위험 품목(위치를 꼭 골라야 확정하는 품목)을 반입 규칙 유무와 나눈다. 규칙을 늘려도 위치를 묻는 품목은 그대로다.
ALTER TABLE catalog_item ADD COLUMN restricted BOOLEAN NOT NULL DEFAULT false;
UPDATE catalog_item c SET restricted = true
WHERE EXISTS (SELECT 1 FROM carriage_rule r WHERE r.catalog_item_id = c.id);
