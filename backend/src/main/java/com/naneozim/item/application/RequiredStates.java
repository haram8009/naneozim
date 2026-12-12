package com.naneozim.item.application;

import com.naneozim.item.domain.PackingValues;
import java.sql.Types;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * 필수 짐의 멤버별 값 행을 만든다. 참여(DefaultItemList)와 같은 trip 행 잠금을 먼저 잡아야 값 행이 빠지지 않는다(log 12/10 필수 짐 값 행과
 * 잠금). 부르는 쪽의 트랜잭션 안에서 쓴다.
 */
@Component
class RequiredStates {

  private final JdbcClient jdbc;

  RequiredStates(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  void lockTrip(long tripId) {
    jdbc.sql("select id from trip where id = :tripId for update")
        .param("tripId", tripId)
        .query(Long.class)
        .single();
  }

  /** 부른 사람의 값은 mine으로, 나가지 않은 다른 멤버의 값은 수량 1, 품목의 예상 무게, 그 멤버의 기본 위치, 체크 안 함으로 만든다. */
  void create(long itemId, long tripId, long me, Long catalogId, PackingValues mine) {
    jdbc.sql(
            """
            insert into required_item_state (item_id, member_id, trip_id, quantity, weight_g,
                                             weight_estimated, location, checked, updated_at)
            values (:itemId, :memberId, :tripId, :quantity, :weightG, :estimated, :location,
                    :checked, now())
            """)
        .param("itemId", itemId)
        .param("memberId", me)
        .param("tripId", tripId)
        .param("quantity", mine.quantity())
        .param("weightG", mine.weightG(), Types.INTEGER)
        .param("estimated", mine.weightEstimated())
        .param("location", mine.location() == null ? null : mine.location().name(), Types.VARCHAR)
        .param("checked", mine.checked())
        .update();
    jdbc.sql(
            """
            insert into required_item_state (item_id, member_id, trip_id, quantity, weight_g,
                                             weight_estimated, location, checked, updated_at)
            select :itemId, m.id, m.trip_id, 1, c.default_weight_g, c.id is not null,
            """
                + PackingDefaults.locationSql(":catalogId", "m.id")
                + """
                   , false, now()
            from member m
            left join catalog_item c on c.id = :catalogId
            where m.trip_id = :tripId and m.left_at is null
            on conflict (item_id, member_id) do nothing
            """)
        .param("itemId", itemId)
        .param("catalogId", catalogId, Types.BIGINT)
        .param("tripId", tripId)
        .update();
  }
}
