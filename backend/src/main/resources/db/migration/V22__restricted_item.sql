-- 위치 선택은 품목 기준이다. 해당 노선의 판정이나 출처 유무로 판단하지 않는다.
CREATE FUNCTION is_restricted_item(item_id BIGINT) RETURNS BOOLEAN
LANGUAGE sql STABLE AS $$
    SELECT EXISTS (SELECT 1 FROM carriage_rule r WHERE r.catalog_item_id = $1)
$$;
