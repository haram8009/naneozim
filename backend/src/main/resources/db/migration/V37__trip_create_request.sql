-- 여행방 만들기의 재전송 기록(#749, log 12/24). 같은 사용자가 같은 멱등키로 다시 보내면 처음 만든 방을 준다.
-- 새 표만 더하므로 이전 앱과도 함께 동작한다
CREATE TABLE trip_create_request (
    user_id         bigint      NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    idempotency_key uuid        NOT NULL,
    -- 키를 먼저 잡고 같은 트랜잭션에서 방을 만든 뒤 채운다. 커밋된 행에는 늘 값이 있다
    trip_id         bigint      REFERENCES trip (id) ON DELETE CASCADE,
    created_at      timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, idempotency_key)
);

-- 방을 지울 때 함께 지울 행을 찾는다
CREATE INDEX trip_create_request_trip_idx ON trip_create_request (trip_id);
