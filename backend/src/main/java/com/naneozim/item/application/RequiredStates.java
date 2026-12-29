package com.naneozim.item.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.item.domain.PackingValues;
import com.naneozim.item.domain.RequiredItemState;
import com.naneozim.item.domain.RequiredItemStateRepository;
import com.naneozim.member.application.Membership;
import java.sql.Types;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * 필수 짐의 멤버별 값 행을 만든다. 참여(DefaultItemList)와 같은 trip 행 잠금을 먼저 잡아야 값 행이 빠지지 않는다(log 12/10 필수 짐 값 행과
 * 잠금). 부르는 쪽의 트랜잭션 안에서 쓴다.
 */
@Component
class RequiredStates {

  private final JdbcClient jdbc;
  private final Membership membership;
  private final JsonMapper json;
  private final RequiredItemStateRepository states;

  RequiredStates(
      JdbcClient jdbc, Membership membership, JsonMapper json, RequiredItemStateRepository states) {
    this.jdbc = jdbc;
    this.membership = membership;
    this.json = json;
    this.states = states;
  }

  /** 그 멤버의 값. 없으면 404. */
  PackingValues mine(long itemId, long me) {
    return states
        .findById(new RequiredItemState.Key(itemId, me))
        .map(RequiredItemState::getValues)
        .orElseThrow(() -> ApiException.of(ErrorCode.ITEM_NOT_FOUND));
  }

  void lockTrip(long tripId) {
    jdbc.sql("select id from trip where id = :tripId for update")
        .param("tripId", tripId)
        .query(Long.class)
        .single();
  }

  /**
   * 부른 사람의 값은 mine으로, 나가지 않은 다른 멤버의 값은 수량 1, 품목의 예상 무게, 그 멤버의 기본 위치, 체크 안 함으로 만든다. {@link
   * #lockTrip}을 기다리는 동안 부른 사람이 나갔으면 없는 방과 같은 404다(#467).
   */
  void create(long itemId, long tripId, long me, Long catalogId, PackingValues mine) {
    if (!membership.isActiveMember(me, tripId)) {
      throw ApiException.of(ErrorCode.TRIP_NOT_FOUND);
    }
    jdbc.sql(
            """
            insert into required_item_state (item_id, member_id, trip_id, quantity, weight_g,
                                             weight_estimated, weight_source, location, conditions,
                                             checked, updated_at)
            values (:itemId, :memberId, :tripId, :quantity, :weightG, :estimated, :source, :location,
                    cast(:conditions as jsonb), :checked, now())
            """)
        .param("itemId", itemId)
        .param("memberId", me)
        .param("tripId", tripId)
        .param("quantity", mine.quantity())
        .param("weightG", mine.weightG(), Types.INTEGER)
        .param("estimated", mine.weightEstimated())
        .param(
            "source",
            mine.weightSource() == null ? null : mine.weightSource().name(),
            Types.VARCHAR)
        .param(
            "conditions",
            mine.conditions() == null ? null : json.writeValueAsString(mine.conditions()),
            Types.VARCHAR)
        .param("location", mine.location() == null ? null : mine.location().name(), Types.VARCHAR)
        .param("checked", mine.checked())
        .update();
    jdbc.sql(
            """
            insert into required_item_state (item_id, member_id, trip_id, quantity, weight_g,
                                             weight_estimated, weight_source, location, checked, updated_at)
            select :itemId, m.id, m.trip_id, 1, c.default_weight_g, c.id is not null,
                   case when c.id is not null then 'CATALOG' end,
            """
                + PackingDefaults.ownLocationSql(":catalogId", "m.id")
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
