package com.naneozim.carriage.application;

import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 멤버별 기내·위탁 짐 합계(api.md 수하물 계산, S18·S19). 멤버의 짐은 자기 개인 짐, 필수 짐의 자기 값, 자기가 담당한 공용 짐이다. 짐마다 무게 × 수량을
 * 위치(CABIN·CHECKED)별로 더하고, 몸에 지닌 짐(ON_BODY), 위치가 없는 짐, 무게가 없는 짐은 뺀다. 가방 무게는 더하지 않는다(허용량과 함께 보는 쪽이
 * 더한다).
 */
@Service
public class PackedWeights {

  private final JdbcClient jdbc;

  PackedWeights(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** 기내·위탁 짐 합계(g). 가방 무게 제외. 수량·무게에 상한이 없어 bigint로 세고 int 최댓값에서 자른다. */
  public record BagTotals(int cabinTotalG, int checkedTotalG) {}

  /** 여행방의 나가지 않은 멤버마다 합계. 짐이 없는 멤버는 0. */
  @Transactional(readOnly = true)
  public Map<Long, BagTotals> byMember(long tripId) {
    return jdbc
        .sql(
            """
            select m.id as member_id,
              least(coalesce(sum(w.weight_g::bigint * w.quantity)
                filter (where w.location = 'CABIN'), 0), 2147483647)::int as cabin,
              least(coalesce(sum(w.weight_g::bigint * w.quantity)
                filter (where w.location = 'CHECKED'), 0), 2147483647)::int as checked
            from member m
            left join (
              select owner_member_id as member_id, location, weight_g, quantity
                from item where trip_id = :trip and category = 'PERSONAL'
              union all
              select assignee_member_id, location, weight_g, quantity
                from item where trip_id = :trip and category = 'SHARED'
              union all
              select member_id, location, weight_g, quantity
                from required_item_state where trip_id = :trip
            ) w on w.member_id = m.id
            where m.trip_id = :trip and m.left_at is null
            group by m.id
            """)
        .param("trip", tripId)
        .query(
            (rs, i) ->
                Map.entry(
                    rs.getLong("member_id"),
                    new BagTotals(rs.getInt("cabin"), rs.getInt("checked"))))
        .list()
        .stream()
        .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
  }
}
