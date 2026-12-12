package com.naneozim.item.application;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 멤버별 준비 진행률과 필수 미체크(S8, api.md 홈 members[]). 분모는 그 멤버의 개인 짐, 필수 짐의 값, 가져가는 공용 짐이다. 멤버마다 묻지 않고 여행방
 * 단위 GROUP BY 한 번으로 구한다(api.md 조회 비용). 퍼센트는 화면이 버림으로 계산한다.
 */
@Service
public class PackingProgress {

  private final JdbcClient jdbc;

  PackingProgress(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public record MemberProgress(int checkedCount, int totalCount, boolean hasUncheckedRequired) {}

  /** 나가지 않은 멤버마다 하나. 짐이 없는 멤버는 0/0. */
  @Transactional(readOnly = true)
  public Map<Long, MemberProgress> forTrip(long tripId) {
    Map<Long, MemberProgress> result = new LinkedHashMap<>();
    jdbc.sql(
            """
            select m.id as member_id,
                   count(*) filter (where x.checked) as checked_count,
                   count(x.checked) as total_count,
                   coalesce(bool_or(x.required and not x.checked), false) as unchecked_required
            from member m
            left join (
                select owner_member_id as member_id, checked, false as required
                from item where trip_id = :tripId and category = 'PERSONAL'
                union all
                select assignee_member_id, checked, false
                from item where trip_id = :tripId and category = 'SHARED'
                  and assignee_member_id is not null
                union all
                select member_id, checked, true
                from required_item_state where trip_id = :tripId
            ) x on x.member_id = m.id
            where m.trip_id = :tripId and m.left_at is null
            group by m.id
            order by m.id
            """)
        .param("tripId", tripId)
        .query(
            (rs, row) ->
                result.put(
                    rs.getLong("member_id"),
                    new MemberProgress(
                        rs.getInt("checked_count"),
                        rs.getInt("total_count"),
                        rs.getBoolean("unchecked_required"))))
        .list();
    return result;
  }
}
