package com.naneozim.recommendation.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.member.application.AiPreferences;
import com.naneozim.recommendation.infra.*;
import com.naneozim.recommendation.infra.ResponsesOutcome.*;
import com.naneozim.support.*;
import com.naneozim.trip.domain.Route;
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
  @Autowired CallRateLimiter limiter;
  @Autowired AiPreferences preferences;
  @Autowired JdbcTemplate jdbc;
  long user;
  LocalDate today = AiBudget.day(Instant.now());

  @BeforeEach
  void start() {
    limiter.clear();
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
    var channels = List.of(Attempt.TEXT, Attempt.NAME_MATCH, Attempt.CONFIRMED_PHOTO);
    for (var a : channels) assertThat(send(a, "a")).isEqualTo(new Failed(ModelFailure.DECLINED));
    preferences.update(user, "TEXT", false, 2);
    for (var a : channels) assertThat(send(a, "a")).isEqualTo(new Failed(ModelFailure.DECLINED));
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
      boolean text = channel.equals("TEXT");
      preferences.update(user, channel, true, text ? 2 : 1);
      jdbc.update("insert into ai_daily values(?,?,?,?)", user, today, channel, text ? 29 : 9);
      race(text ? Attempt.TEXT : Attempt.CONFIRMED_PHOTO);
    }
    assertThat(jdbc.queryForObject("select won from ai_month", BigDecimal.class))
        .isEqualByComparingTo("0.24");
  }

  @Test
  void 여행지_추천도_월_예산을_공유한다() throws Exception {
    jdbc.update("insert into ai_month values(?,29997.9)", today.withDayOfMonth(1));
    race(Attempt.FIRST);
    assertThat(jdbc.queryForObject("select won from ai_month", BigDecimal.class))
        .isEqualByComparingTo("29998.02");
  }

  @Test
  void 비용표가_없거나_다른_모델이면_차단한다() {
    var prices = new AiBudget.Prices("fake", null, null, null, 0, true, true, true, false);
    assertThat(prices.valid("fake")).isFalse();
    assertThat(prices.valid("other")).isFalse();
  }

  private BigDecimal timeout(Attempt attempt, ResponsesRequest request) {
    jdbc.update("delete from ai_month");
    budget.send(user, attempt, request, () -> new Failed(ModelFailure.TIMEOUT));
    return jdbc.queryForObject("select won from ai_month", BigDecimal.class);
  }

  // 토큰 하나는 1바이트 이상이라 보낸 글의 UTF-8 바이트 수가 입력 토큰의 상한이다(#693)
  @Test
  void 글자만_보내는_호출의_타임아웃은_보낸_바이트만큼만_남긴다() {
    preferences.update(user, "TEXT", true, 2);
    var request = new ResponsesRequest("지시", "same", "fixed", Map.of(), 500);
    // 입력 6 + 4 + 5 + 스키마 2 × 2 + 여유 1000 = 1019토큰 1.019원, 출력 500토큰 1원
    for (var attempt :
        List.of(Attempt.FIRST, Attempt.RETRY, Attempt.TEXT, Attempt.NAME_MATCH, Attempt.BATCH))
      assertThat(timeout(attempt, request)).as(attempt.name()).isEqualByComparingTo("2.019");
  }

  @Test
  void 글이_아주_길어도_모델의_최대_입력까지만_예약한다() {
    var request = new ResponsesRequest("가".repeat(5000), "same", "fixed", Map.of(), 500);
    assertThat(timeout(Attempt.FIRST, request)).isEqualByComparingTo("11");
  }

  @Test
  void 사진_타임아웃은_모델의_최대_입력으로_남긴다() {
    preferences.update(user, "PHOTO", true, 1);
    var request = new ResponsesRequest("test", "same", "photo_items", Map.of(), 500);
    assertThat(timeout(Attempt.CONFIRMED_PHOTO, request)).isEqualByComparingTo("11");
  }

  // 12/23 검증 서버에서 여행지 추천의 실제 입력은 830토큰이었다(#260)
  @Test
  void 여행지_추천의_예약은_실제보다_크고_최대_입력보다_훨씬_작다() {
    var request =
        new ResponsesRequest(
            TagPrompt.INSTRUCTIONS,
            TagPrompt.input("포르투", Route.INTERNATIONAL, 6),
            TagPrompt.SCHEMA_NAME,
            TagPrompt.SCHEMA,
            TagPrompt.MAX_OUTPUT_TOKENS);
    assertThat(budget.inputLimit(Attempt.FIRST, request)).isBetween(830, 9_999);
  }
}
