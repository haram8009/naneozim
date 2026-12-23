package com.naneozim.carriage.application;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** SQL로 반입 규칙을 바꿔도 공유 화면에서 비공개 짐을 읽지 않고 확정 표시를 갱신한다. */
@Service
public class RuleRefresh {
  private final JdbcClient jdbc;
  private final TransactionTemplate transaction;
  private final Confirmation confirmation;
  private String previous;

  RuleRefresh(JdbcClient jdbc, TransactionTemplate transaction, Confirmation confirmation) {
    this.jdbc = jdbc;
    this.transaction = transaction;
    this.confirmation = confirmation;
  }

  private record Target(long tripId, long memberId) {}

  @Scheduled(cron = "${packing.rules.refresh-cron:0 * * * * *}")
  public synchronized void refresh() {
    // 변경된 행 버전과 검토 기한 경과 여부만 비교한다. 삭제와 일괄 교체도 감지한다.
    String revision =
        jdbc.sql(
                """
      select jsonb_build_array(
        (select jsonb_agg(xmin::text order by xmin::text) from carriage_rule),
        (select jsonb_agg(xmin::text order by xmin::text) from carriage_review),
        (select count(*) from carriage_review where review_due_at < (now() at time zone 'Asia/Seoul')::date)
      )::text
      """)
            .query(String.class)
            .single();
    if (revision.equals(previous)) return;
    for (var target :
        jdbc.sql(
                """
      select m.trip_id, m.id as member_id from member m join trip t on t.id=m.trip_id
      where t.closed_at is null and m.left_at is null order by m.id
      """)
            .query(Target.class)
            .list()) {
      transaction.executeWithoutResult(
          status -> {
            if (jdbc.sql("select id from trip where id=? and closed_at is null for share")
                .param(target.tripId())
                .query(Long.class)
                .optional()
                .isPresent()) confirmation.recheckMember(target.tripId(), target.memberId());
          });
    }
    previous = revision;
  }
}
