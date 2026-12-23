package com.naneozim.onboarding.application;

import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** 여행방 만들기의 재전송 기록(#749). 방을 만드는 트랜잭션 안에서만 쓴다. 실패하면 키도 함께 되돌아간다. */
@Component
class TripCreateRequests {

  private final JdbcClient jdbc;

  TripCreateRequests(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** 키를 먼저 잡는다. 같은 키의 앞 요청이 진행 중이면 끝나기를 기다리고, 이미 만든 방이 있으면 그 공개 ID를 준다. */
  Optional<String> claim(long userId, UUID key) {
    int claimed =
        jdbc.sql(
                """
                insert into trip_create_request (user_id, idempotency_key)
                values (:userId, :key)
                on conflict do nothing
                """)
            .param("userId", userId)
            .param("key", key)
            .update();
    if (claimed == 1) {
      return Optional.empty();
    }
    return Optional.of(
        jdbc.sql(
                """
                select t.public_id
                  from trip_create_request r
                  join trip t on t.id = r.trip_id
                 where r.user_id = :userId and r.idempotency_key = :key
                """)
            .param("userId", userId)
            .param("key", key)
            .query(String.class)
            .single());
  }

  void complete(long userId, UUID key, long tripId) {
    jdbc.sql(
            """
            update trip_create_request set trip_id = :tripId
             where user_id = :userId and idempotency_key = :key
            """)
        .param("tripId", tripId)
        .param("userId", userId)
        .param("key", key)
        .update();
  }
}
