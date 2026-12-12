package com.naneozim.baggage.application;

import com.naneozim.baggage.domain.BaggageValues;
import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.member.application.Membership;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 수하물 허용량 저장과 조회(api.md 수하물·확정·반입 검사, S18). */
@Service
public class BaggageService {

  private static final String SELECT =
      "select member_id, no_flight, cabin_allowance_g, checked_allowance_g, bag_weight_g"
          + " from member_baggage";

  private final Membership membership;
  private final JdbcClient jdbc;

  BaggageService(Membership membership, JdbcClient jdbc) {
    this.membership = membership;
    this.jdbc = jdbc;
  }

  /**
   * 부른 사람의 허용량을 저장한다. 항공편 없음이면 허용량은 보내도 비우고, 아니면 둘 다 필수다. 가방 무게가 없으면 0. 값이 실제로 바뀌면 내 확정을 푼다(S19,
   * NT23). 행은 멤버마다 하나라 같은 사람이 동시에 보내도 upsert로 하나만 남는다.
   */
  @Transactional
  public BaggageValues save(
      long tripId,
      long userId,
      boolean noFlight,
      Integer cabinAllowanceG,
      Integer checkedAllowanceG,
      Integer bagWeightG) {
    long me = membership.requireMemberId(tripId, userId);
    int bag = bagWeightG == null ? 0 : bagWeightG;
    BaggageValues next;
    if (noFlight) {
      next = BaggageValues.noFlight(bag);
    } else if (cabinAllowanceG == null || checkedAllowanceG == null) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    } else {
      next = BaggageValues.flight(cabinAllowanceG, checkedAllowanceG, bag);
    }
    // 이전 값을 읽기 전에 멤버 행을 잠근다. 같은 멤버의 저장이 겹치면 잠그지 않은 쪽은 커밋 전의 다른 저장을 못 보고 옛 값과 비교해,
    // 그 사이 바뀐 값으로 한 확정(S19, NT23)을 풀지 못한다. 확정도 같은 행을 잠그고 허용량을 검사한다.
    // 잠근 뒤 나가지 않았는지 다시 본다(그 사이 나갔으면 없는 방과 같은 404)
    jdbc.sql(
            "select id from member where id = :member and trip_id = :trip and left_at is null"
                + " for update")
        .param("member", me)
        .param("trip", tripId)
        .query(Long.class)
        .optional()
        .orElseThrow(() -> ApiException.of(ErrorCode.TRIP_NOT_FOUND));
    Optional<BaggageValues> before = find(me);
    jdbc.sql(
            """
            insert into member_baggage
              (member_id, no_flight, cabin_allowance_g, checked_allowance_g, bag_weight_g, updated_at)
            values (:member, :noFlight, :cabin, :checked, :bag, now())
            on conflict (member_id) do update set
              no_flight = excluded.no_flight,
              cabin_allowance_g = excluded.cabin_allowance_g,
              checked_allowance_g = excluded.checked_allowance_g,
              bag_weight_g = excluded.bag_weight_g,
              updated_at = excluded.updated_at
            """)
        .param("member", me)
        .param("noFlight", next.noFlight())
        .param("cabin", next.cabinAllowanceG())
        .param("checked", next.checkedAllowanceG())
        .param("bag", next.bagWeightG())
        .update();
    if (!before.equals(Optional.of(next))) {
      jdbc.sql("update member set confirmed_at = null where id = :member")
          .param("member", me)
          .update();
    }
    return next;
  }

  /** 그 멤버의 허용량. 정하지 않았으면 비어 있다. */
  public Optional<BaggageValues> find(long memberId) {
    return jdbc.sql(SELECT + " where member_id = :member")
        .param("member", memberId)
        .query((rs, i) -> values(rs))
        .optional();
  }

  /** 여행방의 나가지 않은 멤버별 허용량. 정하지 않은 멤버는 담지 않는다. */
  public Map<Long, BaggageValues> findByTrip(long tripId) {
    return jdbc
        .sql(
            SELECT
                + " b join member m on m.id = b.member_id"
                + " where m.trip_id = :trip and m.left_at is null")
        .param("trip", tripId)
        .query((rs, i) -> Map.entry(rs.getLong("member_id"), values(rs)))
        .list()
        .stream()
        .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
  }

  private static BaggageValues values(ResultSet rs) throws SQLException {
    return new BaggageValues(
        rs.getBoolean("no_flight"),
        rs.getObject("cabin_allowance_g", Integer.class),
        rs.getObject("checked_allowance_g", Integer.class),
        rs.getInt("bag_weight_g"));
  }
}
