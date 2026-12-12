-- 지출과 나눌 사람(data-model 경비). 정산은 저장하지 않고 볼 때 계산한다
-- 행은 SQL로만 만들므로 JPA 할당 크기(50)를 맞추지 않는다
CREATE SEQUENCE expense_seq;

CREATE TABLE expense (
    id                      BIGINT      NOT NULL DEFAULT nextval('expense_seq'),
    trip_id                 BIGINT      NOT NULL,
    title                   VARCHAR(20) NOT NULL,
    amount_won              BIGINT      NOT NULL,
    payer_member_id         BIGINT      NOT NULL,
    registered_by_member_id BIGINT      NOT NULL,
    -- 구매 지출이면 공용 짐(S21, #34). 짐 하나에 구매 지출은 한 건
    item_id                 BIGINT,
    idempotency_key         UUID        NOT NULL,
    version                 BIGINT      NOT NULL,
    created_at              TIMESTAMPTZ NOT NULL,
    updated_at              TIMESTAMPTZ NOT NULL,
    CONSTRAINT expense_pk PRIMARY KEY (id),
    CONSTRAINT expense_trip_fk FOREIGN KEY (trip_id) REFERENCES trip (id),
    -- 결제자와 등록자는 그 방의 멤버여야 한다
    CONSTRAINT expense_payer_fk FOREIGN KEY (payer_member_id, trip_id) REFERENCES member (id, trip_id),
    CONSTRAINT expense_registered_by_fk FOREIGN KEY (registered_by_member_id, trip_id)
        REFERENCES member (id, trip_id),
    CONSTRAINT expense_item_fk FOREIGN KEY (item_id) REFERENCES item (id),
    CONSTRAINT expense_item_uk UNIQUE (item_id),
    -- 같은 키로 다시 등록하면 처음 만든 지출을 돌려준다(ON CONFLICT DO NOTHING 뒤 조회)
    CONSTRAINT expense_idempotency_key_uk UNIQUE (idempotency_key),
    -- 나눌 사람 FK가 (지출, 그 방)을 함께 가리키게 한다
    CONSTRAINT expense_id_trip_uk UNIQUE (id, trip_id),
    CONSTRAINT expense_title_ck CHECK (title <> '' AND title = btrim(title)),
    CONSTRAINT expense_amount_ck CHECK (amount_won BETWEEN 1 AND 100000000)
);

CREATE INDEX expense_trip_idx ON expense (trip_id);

-- 1인당 금액은 저장하지 않는다
CREATE TABLE expense_share (
    expense_id BIGINT NOT NULL,
    member_id  BIGINT NOT NULL,
    trip_id    BIGINT NOT NULL,
    CONSTRAINT expense_share_pk PRIMARY KEY (expense_id, member_id),
    CONSTRAINT expense_share_expense_fk FOREIGN KEY (expense_id, trip_id)
        REFERENCES expense (id, trip_id) ON DELETE CASCADE,
    CONSTRAINT expense_share_member_fk FOREIGN KEY (member_id, trip_id) REFERENCES member (id, trip_id)
);

CREATE INDEX expense_share_member_idx ON expense_share (member_id);
