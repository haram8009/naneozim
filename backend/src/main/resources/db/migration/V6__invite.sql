-- 초대 링크(data-model invite). 만료는 없고, 폐기한 링크는 revoked_at을 적는다
CREATE SEQUENCE invite_seq START WITH 1 INCREMENT BY 50;

CREATE TABLE invite (
    id         BIGINT      NOT NULL DEFAULT nextval('invite_seq'),
    trip_id    BIGINT      NOT NULL,
    -- 무작위 128비트 이상, base64url
    token      VARCHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    CONSTRAINT invite_pk PRIMARY KEY (id),
    CONSTRAINT invite_trip_fk FOREIGN KEY (trip_id) REFERENCES trip (id),
    CONSTRAINT invite_token_uk UNIQUE (token)
);

-- 쓸 수 있는 링크는 여행방마다 하나다
CREATE UNIQUE INDEX invite_trip_active_uk ON invite (trip_id) WHERE revoked_at IS NULL;
