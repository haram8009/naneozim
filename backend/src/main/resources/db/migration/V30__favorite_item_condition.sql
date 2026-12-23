-- 자주 챙기는 짐의 추가 조건(S28 #617). item.conditions와 같은 모양이고 NULL이면 아는 것이 없다
ALTER TABLE favorite_item ADD COLUMN conditions JSONB;
