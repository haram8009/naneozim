-- 여행방과 멤버(data-model 사람과 여행방). 다른 테이블(invite, member_baggage, item …)은 쓰는 PR에서 더한다
CREATE SEQUENCE trip_seq START WITH 1 INCREMENT BY 50;
CREATE SEQUENCE member_seq START WITH 1 INCREMENT BY 50;

CREATE TABLE trip (
    id             BIGINT       NOT NULL DEFAULT nextval('trip_seq'),
    destination    VARCHAR(20)  NOT NULL,
    route          VARCHAR(20)  NOT NULL,
    lodging_type   VARCHAR(20),
    start_date     DATE         NOT NULL,
    end_date       DATE         NOT NULL,
    host_member_id BIGINT,
    closed_at      TIMESTAMPTZ,
    created_at     TIMESTAMPTZ  NOT NULL,
    CONSTRAINT trip_pk PRIMARY KEY (id),
    CONSTRAINT trip_destination_ck CHECK (destination <> '' AND destination = btrim(destination)),
    CONSTRAINT trip_route_ck CHECK (route IN ('DOMESTIC', 'INTERNATIONAL')),
    CONSTRAINT trip_dates_ck CHECK (end_date >= start_date)
);

CREATE TABLE member (
    id             BIGINT       NOT NULL DEFAULT nextval('member_seq'),
    trip_id        BIGINT       NOT NULL,
    user_id        BIGINT       NOT NULL,
    name           VARCHAR(10)  NOT NULL,
    joined_at      TIMESTAMPTZ  NOT NULL,
    left_at        TIMESTAMPTZ,
    confirmed_at   TIMESTAMPTZ,
    last_opened_at TIMESTAMPTZ,
    CONSTRAINT member_pk PRIMARY KEY (id),
    CONSTRAINT member_trip_fk FOREIGN KEY (trip_id) REFERENCES trip (id),
    CONSTRAINT member_user_fk FOREIGN KEY (user_id) REFERENCES app_user (id),
    CONSTRAINT member_name_ck CHECK (name <> '' AND name = btrim(name)),
    -- 다시 참여하면 이 행을 다시 쓴다(left_at을 비운다)
    CONSTRAINT member_trip_user_uk UNIQUE (trip_id, user_id),
    -- 방장 FK가 (멤버, 그 방)을 함께 가리키게 한다
    CONSTRAINT member_id_trip_uk UNIQUE (id, trip_id)
);

-- 나가지 않은 멤버끼리만 이름이 겹치지 않는다
CREATE UNIQUE INDEX member_trip_name_active_uk ON member (trip_id, name) WHERE left_at IS NULL;
-- GET /me: 로그인한 사람의 멤버 행
CREATE INDEX member_user_idx ON member (user_id);

-- trip과 member가 서로를 가리키므로 두 테이블을 만든 뒤 더한다. 방장은 그 방의 멤버여야 한다
-- (host_member_id가 NULL이면 검사하지 않는다)
ALTER TABLE trip
    ADD CONSTRAINT trip_host_member_fk FOREIGN KEY (host_member_id, id) REFERENCES member (id, trip_id);
