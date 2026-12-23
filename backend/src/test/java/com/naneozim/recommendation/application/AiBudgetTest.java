package com.naneozim.recommendation.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.member.application.AiPreferences;
import com.naneozim.recommendation.infra.*;
import com.naneozim.recommendation.infra.ResponsesOutcome.*;
import com.naneozim.support.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

@IntegrationTest
class AiBudgetTest {
  @Autowired AiBudget budget;
  @Autowired AiPreferences preferences;
  @Autowired JdbcTemplate jdbc;
  long user;
  LocalDate today = AiBudget.day(Instant.now());

  @BeforeEach
  void start() {
    user = new TripFixtures(jdbc).user(436991234L);
    jdbc.update("delete from ai_daily where user_id=?", user);
    jdbc.update("delete from ai_preference where user_id=?", user);
    jdbc.update("delete from ai_month");
  }

  @AfterEach
  void clean() {
    jdbc.update("delete from ai_month");
  }

  ResponsesOutcome send(Attempt attempt, String name) {
    var request = new ResponsesRequest("test", name, "fixed", Map.of(), 500);
    return budget.send(user, attempt, request, () -> new Completed("ok", new Usage(100, 10)));
  }

  @Test
  void 거절과_미선택은_호출과_비용이_없다() {
    preferences.update(user, "TEXT", false, 1);
    for (var a : List.of(Attempt.TEXT, Attempt.NAME_MATCH, Attempt.CONFIRMED_PHOTO))
      assertThat(send(a, "a")).isEqualTo(new Failed(ModelFailure.OFF));
    assertThat(jdbc.queryForObject("select count(*) from ai_month", Integer.class)).isZero();
  }

  @Test
  void 자정에_날짜가_바뀐다() {
    Instant midnight = Instant.parse("2026-12-31T15:00:00Z");
    assertThat(AiBudget.day(midnight.minusNanos(1))).isEqualTo("2026-12-31");
    assertThat(AiBudget.day(midnight)).isEqualTo("2027-01-01");
  }

  void race(Attempt a) throws Exception {
    List<Callable<ResponsesOutcome>> calls = List.of(() -> send(a, "a"), () -> send(a, "b"));
    assertThat(Concurrent.atOnce(calls)).filteredOn(Completed.class::isInstance).hasSize(1);
  }

  @Test
  void 마지막_한_건만_예약하고_실비로_정산한다() throws Exception {
    for (String channel : List.of("TEXT", "PHOTO")) {
      preferences.update(user, channel, true, 1);
      boolean text = channel.equals("TEXT");
      jdbc.update("insert into ai_daily values(?,?,?,?)", user, today, channel, text ? 29 : 9);
      race(text ? Attempt.TEXT : Attempt.CONFIRMED_PHOTO);
    }
    assertThat(jdbc.queryForObject("select won from ai_month", BigDecimal.class))
        .isEqualByComparingTo("0.24");
  }

  @Test
  void 여행지_추천도_월_예산을_공유한다() throws Exception {
    jdbc.update("insert into ai_month values(?,29989)", today.withDayOfMonth(1));
    race(Attempt.FIRST);
    assertThat(jdbc.queryForObject("select won from ai_month", BigDecimal.class))
        .isEqualByComparingTo("29989.12");
  }

  @Test
  void 비용표가_없거나_다른_모델이면_차단한다() {
    var prices = new AiBudget.Prices("fake", null, null, null, 0, true, true, true, false);
    assertThat(prices.valid("fake")).isFalse();
    assertThat(prices.valid("other")).isFalse();
  }

  @Test
  void 같은_요청이_처리_중이면_한_번만_예약한다() {
    preferences.update(user, "TEXT", true, 1);
    var request = new ResponsesRequest("test", "same", "fixed", Map.of(), 500);
    budget.send(
        user,
        Attempt.TEXT,
        request,
        () -> {
          assertThat(send(Attempt.TEXT, "same")).isEqualTo(new Failed(ModelFailure.RATE_LIMITED));
          return new Failed(ModelFailure.TIMEOUT);
        });
    assertThat(jdbc.queryForObject("select won from ai_month", BigDecimal.class))
        .isEqualByComparingTo("11");
  }
}
