-- 멤버의 수하물 허용량(data-model member_baggage, S18). 허용량을 정하지 않은 멤버는 행이 없다
CREATE TABLE member_baggage (
    member_id           BIGINT      NOT NULL,
    no_flight           BOOLEAN     NOT NULL,
    cabin_allowance_g   INTEGER,
    checked_allowance_g INTEGER,
    -- 위탁 가방 무게. 위탁 허용량이 0이면 기내 합계에 더한다
    bag_weight_g        INTEGER     NOT NULL DEFAULT 0,
    updated_at          TIMESTAMPTZ NOT NULL,
    CONSTRAINT member_baggage_pk PRIMARY KEY (member_id),
    CONSTRAINT member_baggage_member_fk FOREIGN KEY (member_id) REFERENCES member (id),
    CONSTRAINT member_baggage_allowance_ck CHECK (
        (no_flight AND cabin_allowance_g IS NULL AND checked_allowance_g IS NULL)
        OR (NOT no_flight
            AND cabin_allowance_g BETWEEN 0 AND 100000
            AND checked_allowance_g BETWEEN 0 AND 100000)
    ),
    CONSTRAINT member_baggage_bag_weight_ck CHECK (bag_weight_g BETWEEN 0 AND 100000)
);
