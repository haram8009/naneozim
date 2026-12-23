package com.naneozim.feedback;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.feedback.application.DailySummary;
import com.naneozim.support.Concurrent;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.TripFixtures;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
class DailySummaryTest {
  private static final Instant MIDNIGHT = Instant.parse("2031-01-01T15:00:00Z");
  @Autowired JdbcTemplate jdbc;
  @Autowired TransactionTemplate tx;
  long user;
  final List<String> sent = new CopyOnWriteArrayList<>();

  @BeforeEach
  void setUp() {
    user = new TripFixtures(jdbc).user(350_000_003L);
  }

  @AfterEach
  void clean() {
    jdbc.update("delete from app_user where id = ?", user);
    jdbc.update("delete from feedback_daily_report where day_kst = date '2031-01-01'");
  }

  long submit(String timestamp) {
    return jdbc.queryForObject(
        """
        insert into feedback(user_id, category, text, screen, version, idempotency_key, created_at)
        values (?, 'BUG','사진 인식 원문과 개인 품목명', 'token','secret',gen_random_uuid(),?::timestamptz)
        returning id
        """,
        Long.class,
        user,
        timestamp);
  }

  void mark(long id) {
    jdbc.update("update feedback set p0_alert = 'PENDING' where id = ? and p0_alert is null", id);
  }

  @Test
  void 한국_시간_전날의_미승인_의견까지_건수만_한번_보낸다() {
    submit("2030-12-31 23:59:59+09");
    submit("2031-01-01 00:00:00+09");
    submit("2031-01-01 23:59:59.999999+09");
    submit("2031-01-02 00:00:00+09");
    new DailySummary(jdbc, tx, sent::add).run(MIDNIGHT);
    new DailySummary(jdbc, tx, sent::add).run(MIDNIGHT.plusSeconds(60));
    assertThat(sent).containsExactly("2031-01-01 의견 접수 2건");
  }

  @Test
  void 일일_보고를_보낸_뒤에도_P0를_별도로_한번_알린다() throws Exception {
    var job = new DailySummary(jdbc, tx, sent::add);
    job.run(MIDNIGHT);
    long id = submit("2031-01-02 00:00:01+09");
    mark(id);
    mark(submit("2031-01-02 00:00:02+09"));
    Callable<Boolean> run =
        () -> {
          job.run(MIDNIGHT.plusSeconds(10));
          return true;
        };
    Concurrent.atOnce(List.of(run, run));
    mark(id);
    job.run(MIDNIGHT.plusSeconds(30));
    assertThat(sent).containsExactly("2031-01-01 의견 접수 0건", "긴급 P0 의견 2건");
  }

  @Test
  void 긴급_전송이_실패해도_일일_보고는_보내고_긴급만_재시도한다() {
    mark(submit("2031-01-01 09:00:00+09"));
    new DailySummary(
            jdbc,
            tx,
            message -> {
              if (message.startsWith("긴급")) throw new IllegalStateException("secret");
              sent.add(message);
            })
        .run(MIDNIGHT);
    new DailySummary(jdbc, tx, sent::add).run(MIDNIGHT);
    assertThat(sent).containsExactly("2031-01-01 의견 접수 1건", "긴급 P0 의견 1건");
  }

  @Test
  void 일일_보고가_실패하면_다음_실행에서_다시_보낸다() throws Exception {
    new DailySummary(
            jdbc,
            tx,
            message -> {
              throw new IllegalStateException();
            })
        .run(MIDNIGHT);
    Callable<Boolean> run =
        () -> {
          new DailySummary(jdbc, tx, sent::add).run(MIDNIGHT);
          return true;
        };
    Concurrent.atOnce(List.of(run, run));
    assertThat(sent).containsExactly("2031-01-01 의견 접수 0건");
  }

  @Test
  void 탈퇴로_삭제된_의견은_긴급_알림도_사라진다() {
    mark(submit("2031-01-01 09:00:00+09"));
    jdbc.update("delete from app_user where id = ?", user);
    new DailySummary(jdbc, tx, sent::add).run(MIDNIGHT);
    assertThat(sent).containsExactly("2031-01-01 의견 접수 0건");
  }
}
