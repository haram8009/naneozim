package com.naneozim.retention.application;

import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 보관 기간이 지난 여행방을 찾아 딸린 기록까지 지운다. 여러 패키지의 표를 한 번에 지우므로 엔티티 대신 SQL을 쓴다. */
@Component
class ExpiredTrips {

  /**
   * 이보다 먼저 닫혔거나, 닫히지 않았고 이보다 먼저 마지막으로 쓴 방이 대상이다. 모의 방은 닫혔는지와 관계없이 demoUsedBefore보다 먼저 마지막으로 쓴 방이
   * 대상이다.
   */
  record Cutoff(
      OffsetDateTime closedBefore, OffsetDateTime usedBefore, OffsetDateTime demoUsedBefore) {}

  // last_opened_at은 홈을 열 때만 바뀐다. 다른 화면만 쓰는 방을 지우지 않게 기록을 고친 때도 함께 본다.
  // 닫은 것도 쓴 것으로 센다. 실제 방은 닫히면 30일 기준으로 넘어가므로 모의 방에만 영향이 있다
  private static final String LAST_USED =
      """
      greatest(
          t.created_at,
          t.closed_at,
          (select max(greatest(m.joined_at, m.last_opened_at, m.confirmed_at, m.left_at,
                              m.initial_items_chosen_at))
             from member m where m.trip_id = t.id),
          (select max(i.updated_at) from item i where i.trip_id = t.id),
          (select max(s.updated_at) from required_item_state s where s.trip_id = t.id),
          (select max(e.updated_at) from expense e where e.trip_id = t.id),
          (select max(b.updated_at) from member_baggage b
             join member m on m.id = b.member_id where m.trip_id = t.id)
      )
      """;

  private static final String EXPIRED =
      "(t.closed_at < :closedBefore"
          + " or (t.closed_at is null and "
          + LAST_USED
          + " < :usedBefore)"
          + " or (t.beta_cohort = 'DEMO' and "
          + LAST_USED
          + " < :demoUsedBefore))";

  // 쓰기 잠금 순서(trip → member → item → expense)대로 모두 잠근다. 새 행은 trip 잠금이 막는다
  private static final List<String> LOCKS =
      List.of(
          "select id from trip where id = :tripId for update nowait",
          "select id from member where trip_id = :tripId for update nowait",
          "select member_id from member_baggage"
              + " where member_id in (select id from member where trip_id = :tripId)"
              + " for update nowait",
          "select id from item where trip_id = :tripId for update nowait",
          "select item_id from required_item_state where trip_id = :tripId for update nowait",
          "select id from expense where trip_id = :tripId for update nowait");

  // 참조하는 쪽부터 지운다. 지출은 분담을, 짐은 필수 짐 상태를 함께 지운다(ON DELETE CASCADE)
  private static final List<String> DELETES =
      List.of(
          "update trip set host_member_id = null where id = :tripId",
          "delete from expense where trip_id = :tripId",
          "delete from item where trip_id = :tripId",
          "delete from member_baggage"
              + " where member_id in (select id from member where trip_id = :tripId)",
          "delete from trip_recommendation where trip_id = :tripId",
          "delete from invite where trip_id = :tripId",
          "delete from member where trip_id = :tripId",
          "delete from trip where id = :tripId");

  private final JdbcClient jdbc;

  ExpiredTrips(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Transactional(readOnly = true)
  public List<Long> find(Cutoff cutoff) {
    return jdbc.sql("select t.id from trip t where " + EXPIRED + " order by t.id")
        .param("closedBefore", cutoff.closedBefore())
        .param("usedBefore", cutoff.usedBefore())
        .param("demoUsedBefore", cutoff.demoUsedBefore())
        .query(Long.class)
        .list();
  }

  /**
   * 방의 행을 모두 잠근 뒤 다시 보고, 찾은 뒤에 누가 방을 열었거나 고쳤으면 지우지 않고 false. 커밋 전의 수정은 보이지 않으므로, 누가 쓰는 중이라 잠그지 못하면
   * PessimisticLockingFailureException으로 끝낸다. 기다리지 않아(NOWAIT) 다른 요청과 교착하지 않는다.
   */
  @Transactional
  public boolean deleteIfExpired(long tripId, Cutoff cutoff) {
    LOCKS.forEach(sql -> jdbc.sql(sql).param("tripId", tripId).query(Long.class).list());
    boolean expired =
        jdbc.sql("select exists (select 1 from trip t where t.id = :tripId and " + EXPIRED + ")")
            .param("tripId", tripId)
            .param("closedBefore", cutoff.closedBefore())
            .param("usedBefore", cutoff.usedBefore())
            .param("demoUsedBefore", cutoff.demoUsedBefore())
            .query(Boolean.class)
            .single();
    if (expired) {
      DELETES.forEach(sql -> jdbc.sql(sql).param("tripId", tripId).update());
    }
    return expired;
  }
}
