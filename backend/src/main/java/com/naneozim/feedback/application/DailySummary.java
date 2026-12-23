package com.naneozim.feedback.application;

import java.time.Instant;
import java.time.ZoneId;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** 의견 원문이나 식별자를 읽지 않고 운영자가 표시한 긴급 건수와 전날 접수 건수만 보낸다. */
public record DailySummary(
    JdbcTemplate jdbc, TransactionTemplate tx, Consumer<String> notifyChannel) {
  private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
  private static final Logger log = LoggerFactory.getLogger(DailySummary.class);

  public void run(Instant now) {
    // 한쪽이 실패해도 다른 쪽은 보낸다. 전송 실패 시 상태 변경도 함께 롤백한다.
    attempt(
        "P0",
        () -> {
          int count =
              jdbc.update("update feedback set p0_alert = 'SENT' where p0_alert = 'PENDING'");
          if (count > 0) notifyChannel.accept("긴급 P0 의견 " + count + "건");
        });
    attempt(
        "일일",
        () -> {
          var day = now.atZone(SEOUL).toLocalDate().minusDays(1);
          if (jdbc.update(
                  "insert into feedback_daily_report(day_kst) values (?) on conflict do nothing",
                  day)
              == 0) return;
          var count =
              jdbc.queryForObject(
                  "select count(*) from feedback where created_at >= ? and created_at < ?",
                  Long.class,
                  day.atStartOfDay(SEOUL).toOffsetDateTime(),
                  day.plusDays(1).atStartOfDay(SEOUL).toOffsetDateTime());
          notifyChannel.accept(day + " 의견 접수 " + count + "건");
        });
  }

  private void attempt(String kind, Runnable send) {
    try {
      tx.executeWithoutResult(status -> send.run());
    } catch (RuntimeException ignored) {
      log.warn("의견 {} 알림 실패", kind);
    }
  }
}
