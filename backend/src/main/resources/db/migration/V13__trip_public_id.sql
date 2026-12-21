-- 여행방 공개 ID(ADR 0009, #305). 주소·API에는 이것만 쓰고, 내부 FK·조인은 지금처럼 id(bigint)다.
-- 새 방은 애플리케이션이 만든다. 여기서는 기존 행만 같은 모양(무작위 9바이트의 base64url 12자)으로 채운다.
-- v4 UUID의 앞 6바이트는 모두 무작위라, 두 UUID에서 6바이트와 3바이트를 잘라 9바이트를 만든다.
ALTER TABLE trip ADD COLUMN public_id VARCHAR(16);

UPDATE trip
SET public_id = translate(
        encode(substring(uuid_send(gen_random_uuid()) FROM 1 FOR 6)
                   || substring(uuid_send(gen_random_uuid()) FROM 1 FOR 3), 'base64'),
        '+/', '-_');

ALTER TABLE trip
    ALTER COLUMN public_id SET NOT NULL,
    ADD CONSTRAINT trip_public_id_uk UNIQUE (public_id),
    ADD CONSTRAINT trip_public_id_ck CHECK (public_id ~ '^[A-Za-z0-9_-]{12}$');
