-- 품목의 기본 위치(#795). NULL이면 공통 규칙(위탁, 위탁 허용량이 0kg이면 기내)을 따른다. 개인·필수 짐에만 쓴다.
ALTER TABLE catalog_item ADD COLUMN default_location VARCHAR(20);
ALTER TABLE catalog_item
    ADD CONSTRAINT catalog_item_default_location_ck CHECK (default_location IN ('CABIN', 'ON_BODY'));

-- 탑승할 때 꺼내야 하는 짐이라 부치는 가방에 넣지 않는다. 이미 만든 짐의 위치는 바꾸지 않는다.
UPDATE catalog_item SET default_location = 'ON_BODY' WHERE name IN ('여권', '신분증', '지갑');
