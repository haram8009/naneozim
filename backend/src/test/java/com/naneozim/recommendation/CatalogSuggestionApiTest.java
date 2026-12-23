package com.naneozim.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.recommendation.infra.ModelFailure;
import com.naneozim.support.Concurrent;
import com.naneozim.support.FakeResponsesClient;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tag;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicLong;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 이름 매칭(api.md 이름 매칭, S10, NT105~NT108). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class CatalogSuggestionApiTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(1_000_264_000);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired FakeResponsesClient fake;
  @Autowired MeterRegistry meters;

  TripFixtures fixtures;
  long tripId;
  Cookie haram;
  long powerBank;
  long camera;
  long charger;

  @BeforeEach
  void setUp() throws Exception {
    fake.reset();
    jdbc.update("delete from catalog_suggestion");
    fixtures = new TripFixtures(jdbc);
    tripId = fixtures.trip();
    haram = member("하람");
    powerBank = itemId("보조배터리");
    camera = itemId("카메라");
    charger = itemId("휴대폰 충전기");
  }

  private Cookie member(String name) throws Exception {
    long kakao = KAKAO_IDS.incrementAndGet();
    long user = fixtures.user(kakao);
    fixtures.member(tripId, user, name, Instant.now());
    jdbc.update(
        "insert into ai_preference(user_id, channel, enabled, notice_version) values (?, 'TEXT', true, 2)",
        user);
    return Sessions.login(mvc, kakao);
  }

  private long itemId(String name) {
    return jdbc.queryForObject("select id from catalog_item where name = ?", Long.class, name);
  }

  private ResultActions suggest(Cookie session, String name, boolean consent) throws Exception {
    return mvc.perform(
        post("/trips/{t}/catalog-suggestions", TripFixtures.publicId(tripId))
            .cookie(session)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"%s\",\"externalProcessing\":%s}".formatted(name, consent)));
  }

  private double suggestions(String status) {
    return meters.counter("naneozim.ai.catalog.suggestions", "status", status).count();
  }

  private double reused() {
    return meters.counter("naneozim.ai.catalog.reused").count();
  }

  private int savedRows() {
    return jdbc.queryForObject("select count(*) from catalog_suggestion", Integer.class);
  }

  private void respondIds(long... ids) {
    StringBuilder json = new StringBuilder("{\"ids\":[");
    for (int i = 0; i < ids.length; i++) {
      json.append(i == 0 ? "" : ",").append(ids[i]);
    }
    fake.respondWith(json.append("]}").toString());
  }

  @Test
  @DisplayName("NT105 별칭에 없는 '배터리'는 사전 안의 후보를 READY로 준다")
  void 별칭에_없는_이름은_모델이_고른_사전_안의_후보를_준다() throws Exception {
    respondIds(powerBank, camera);

    suggest(haram, "배터리", true)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("READY"))
        .andExpect(jsonPath("$.candidates[*].name").value(Matchers.contains("보조배터리", "카메라")))
        .andExpect(jsonPath("$.candidates[0].catalogItemId").value(powerBank))
        .andExpect(jsonPath("$.keepsDetail").value(false));

    assertThat(fake.calls()).hasSize(1);
    FakeResponsesClient.Call call = fake.calls().getFirst();
    assertThat(call.timeout()).as("이름 매칭만 6초까지 기다린다").isEqualTo(Duration.ofSeconds(6));
    assertThat(call.request().input())
        .as("이름과 번호. 표준명 목록만 보낸다")
        .contains("배터리", powerBank + ". 보조배터리", camera + ". 카메라");
    assertThat(call.request().reasoningEffort()).as("품목마다 같은 종류인지 따져 보게").isEqualTo("medium");
    assertThat(((Map<?, ?>) call.request().schema().get("properties")).keySet())
        .as("번호만 답한다")
        .isEqualTo(Set.of("ids"));
  }

  @Test
  void 목록_밖_번호_중복_넷째부터는_버린다() throws Exception {
    respondIds(99_999_999L, powerBank, powerBank, camera, charger, itemId("지갑"));

    suggest(haram, "배터리", true)
        .andExpect(jsonPath("$.status").value("READY"))
        .andExpect(
            jsonPath("$.candidates[*].name").value(Matchers.contains("보조배터리", "카메라", "휴대폰 충전기")));
  }

  @Test
  void 그사이_별칭이_있으면_모델_없이_MATCHED와_그_품목을_준다() throws Exception {
    suggest(haram, "배터리 팩", true)
        .andExpect(jsonPath("$.status").value("MATCHED"))
        .andExpect(jsonPath("$.candidates[*].name").value(Matchers.contains("보조배터리")));
    assertThat(fake.calls()).isEmpty();
  }

  @Test
  void 후보가_없으면_NONE과_빈_후보다() throws Exception {
    respondIds();

    suggest(haram, "배터리", true)
        .andExpect(jsonPath("$.status").value("NONE"))
        .andExpect(jsonPath("$.candidates").isEmpty());
  }

  @Test
  @DisplayName("NT106 시간 초과·외부 오류는 200 FAILED이고 저장하지 않는다")
  void 모델이_실패하면_FAILED와_빈_후보이고_다음에_다시_부른다() throws Exception {
    for (ModelFailure failure :
        List.of(ModelFailure.TIMEOUT, ModelFailure.TOO_MANY_REQUESTS, ModelFailure.INCOMPLETE)) {
      fake.failWith(failure);
      suggest(haram, "배터리", true)
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.status").value("FAILED"))
          .andExpect(jsonPath("$.candidates").isEmpty());
    }
    fake.respondWith("{\"ids\":\"잘못된 모양\"}");
    suggest(haram, "배터리", true).andExpect(jsonPath("$.status").value("FAILED"));

    respondIds(powerBank);
    suggest(haram, "배터리", true).andExpect(jsonPath("$.status").value("READY"));
  }

  @Test
  @DisplayName("NT106 계정당 분당 6번째는 FAILED이고, 처음 짐 고르기와 따로 센다")
  void 계정당_분당_5번을_넘으면_FAILED다() throws Exception {
    fake.failWith(ModelFailure.TIMEOUT);
    for (int i = 0; i < 5; i++) {
      suggest(haram, "배터리" + i, true).andExpect(jsonPath("$.status").value("FAILED"));
    }
    respondIds(powerBank);
    suggest(haram, "배터리", true).andExpect(jsonPath("$.status").value("FAILED"));
    assertThat(fake.calls()).as("여섯 번째는 부르지 않는다").hasSize(5);
  }

  @Test
  @DisplayName("NT107 같은 이름은 다른 사람이 찾아도 저장된 결과를 쓰고 모델·횟수에 넣지 않는다")
  void 같은_이름은_저장된_결과를_다시_쓴다() throws Exception {
    respondIds(powerBank, camera);
    suggest(haram, "배터리", true).andExpect(jsonPath("$.status").value("READY"));

    fake.failWith(ModelFailure.TIMEOUT);
    Cookie minji = member("민지");
    suggest(minji, " 배 터리 ", true)
        .andExpect(jsonPath("$.status").value("READY"))
        .andExpect(jsonPath("$.candidates[*].name").value(Matchers.contains("보조배터리", "카메라")));
    respondIds();
    suggest(haram, "배터리", true).andExpect(jsonPath("$.status").value("READY"));
    assertThat(fake.calls()).hasSize(1);
  }

  @Test
  void 품목_사전이_바뀌면_저장된_결과를_쓰지_않고_다시_찾는다() throws Exception {
    respondIds(powerBank);
    suggest(haram, "배터리", true).andExpect(jsonPath("$.status").value("READY"));

    // 품목 수는 그대로이고 표준명만 바뀐다
    jdbc.update("update catalog_item set name = '여분 배터리' where id = ?", camera);
    try {
      respondIds(camera);
      suggest(haram, "배터리", true)
          .andExpect(jsonPath("$.status").value("READY"))
          .andExpect(jsonPath("$.candidates[*].name").value(Matchers.contains("여분 배터리")));
      assertThat(fake.calls()).hasSize(2);
    } finally {
      jdbc.update("update catalog_item set name = '카메라' where id = ?", camera);
    }
  }

  @Test
  @DisplayName("NT107 후보가 없던 이름은 저장하지 않아 다시 찾으면 모델을 다시 부른다")
  void 후보가_없던_이름을_다시_찾으면_후보가_나올_수_있다() throws Exception {
    respondIds();
    suggest(haram, "배터리", true).andExpect(jsonPath("$.status").value("NONE"));
    assertThat(savedRows()).isZero();

    respondIds(powerBank);
    suggest(member("민지"), "배터리", true)
        .andExpect(jsonPath("$.status").value("READY"))
        .andExpect(jsonPath("$.candidates[*].name").value(Matchers.contains("보조배터리")));
    assertThat(fake.calls()).hasSize(2);
  }

  @Test
  void 예전에_저장된_빈_결과는_쓰지_않고_새_후보로_바꾼다() throws Exception {
    respondIds(powerBank);
    suggest(haram, "배터리", true).andExpect(jsonPath("$.status").value("READY"));
    // 빈 답도 저장하던 때의 행. 곧 지워질 만큼 오래됐다
    jdbc.update(
        "update catalog_suggestion set catalog_item_ids = '{}', created_at = now() - interval '89 days'");

    respondIds(camera);
    suggest(haram, "배터리", true)
        .andExpect(jsonPath("$.status").value("READY"))
        .andExpect(jsonPath("$.candidates[*].name").value(Matchers.contains("카메라")));
    suggest(haram, "배터리", true).andExpect(jsonPath("$.status").value("READY"));

    assertThat(fake.calls()).as("바꾼 뒤에는 저장된 결과를 쓴다").hasSize(2);
    assertThat(savedRows()).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "select created_at > now() - interval '1 day' from catalog_suggestion",
                Boolean.class))
        .as("보관 기간도 새로 센다")
        .isTrue();
  }

  @Test
  void 같은_이름을_동시에_찾아도_저장은_한_행이다() throws Exception {
    respondIds(powerBank);
    fake.holdUntilCalls(3);
    Cookie minji = member("민지");
    Cookie junho = member("준호");
    List<Callable<Integer>> requests =
        List.of(haram, minji, junho).stream()
            .map(
                session ->
                    (Callable<Integer>)
                        () -> suggest(session, "배터리", true).andReturn().getResponse().getStatus())
            .toList();

    assertThat(Concurrent.atOnce(requests)).containsOnly(200);
    assertThat(savedRows()).isEqualTo(1);
  }

  @Test
  @DisplayName("NT108 숫자열·연락처는 지우고 보내며, 숫자가 있으면 keepsDetail이다")
  void 민감정보를_지우고_보내고_숫자가_있으면_keepsDetail이다() throws Exception {
    respondIds(powerBank);

    suggest(haram, "배터리 010-1234-5678", true)
        .andExpect(jsonPath("$.status").value("READY"))
        .andExpect(jsonPath("$.keepsDetail").value(true));

    String sent = fake.calls().getFirst().request().input();
    assertThat(sent).contains("배터리").doesNotContain("010").doesNotContain("5678");
  }

  @Test
  void 지운_뒤_비면_모델_없이_NONE이다() throws Exception {
    suggest(haram, "01012345678", true)
        .andExpect(jsonPath("$.status").value("NONE"))
        .andExpect(jsonPath("$.keepsDetail").value(true));
    assertThat(fake.calls()).isEmpty();
  }

  @Test
  void 짧은_수치는_지우지_않는다() throws Exception {
    respondIds(powerBank);

    suggest(haram, "배터리 100Wh", true).andExpect(jsonPath("$.keepsDetail").value(true));
    assertThat(fake.calls().getFirst().request().input()).contains("100Wh");
  }

  @Test
  void 기능을_꺼_두면_OFF와_빈_후보이고_모델을_부르지_않는다() throws Exception {
    fake.setEnabled(false);

    suggest(haram, "배터리", true)
        .andExpect(jsonPath("$.status").value("OFF"))
        .andExpect(jsonPath("$.candidates").isEmpty());
    assertThat(fake.calls()).isEmpty();
  }

  @Test
  @DisplayName("NT108 동의하지 않았거나 이름이 1~20자 밖이면 400이고 모델을 부르지 않는다")
  void 동의_없이_부르거나_이름이_규칙_밖이면_400이다() throws Exception {
    for (ResultActions result :
        List.of(
            suggest(haram, "배터리", false),
            suggest(haram, "   ", true),
            suggest(haram, String.join("", Collections.nCopies(21, "가")), true))) {
      result
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }
    assertThat(fake.calls()).isEmpty();
  }

  @Test
  @DisplayName("NT108 방 멤버가 아니면 404, 로그인이 없으면 401")
  void 멤버가_아니면_404이고_로그인이_없으면_401이다() throws Exception {
    Cookie outsider = Sessions.login(mvc, KAKAO_IDS.incrementAndGet());
    suggest(outsider, "배터리", true)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
    mvc.perform(
            post("/trips/{t}/catalog-suggestions", TripFixtures.publicId(tripId))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"배터리\",\"externalProcessing\":true}"))
        .andExpect(status().isUnauthorized());
    assertThat(fake.calls()).isEmpty();
  }

  @Test
  void 응답_상태별_건수와_저장된_결과_재사용을_센다() throws Exception {
    double ready = suggestions("READY");
    double matched = suggestions("MATCHED");
    double none = suggestions("NONE");
    double failed = suggestions("FAILED");
    double off = suggestions("OFF");
    double reused = reused();

    respondIds(powerBank);
    suggest(haram, "배터리", true).andExpect(jsonPath("$.status").value("READY"));
    suggest(haram, "배 터리", true).andExpect(jsonPath("$.status").value("READY"));
    suggest(haram, "배터리 팩", true).andExpect(jsonPath("$.status").value("MATCHED"));
    suggest(haram, "01012345678", true).andExpect(jsonPath("$.status").value("NONE"));
    fake.failWith(ModelFailure.TIMEOUT);
    suggest(haram, "충전 뭐시기", true).andExpect(jsonPath("$.status").value("FAILED"));
    fake.setEnabled(false);
    suggest(haram, "배터리", true).andExpect(jsonPath("$.status").value("OFF"));
    // 400은 응답 상태가 아니므로 세지 않는다
    suggest(haram, "배터리", false).andExpect(status().isBadRequest());

    assertThat(suggestions("READY") - ready).isEqualTo(2);
    assertThat(suggestions("MATCHED") - matched).isEqualTo(1);
    assertThat(suggestions("NONE") - none).isEqualTo(1);
    assertThat(suggestions("FAILED") - failed).isEqualTo(1);
    assertThat(suggestions("OFF") - off).isEqualTo(1);
    assertThat(reused() - reused).as("두 번째 '배터리'만 저장된 결과").isEqualTo(1);
    List<Tag> tags =
        meters.getMeters().stream()
            .map(Meter::getId)
            .filter(id -> id.getName().startsWith("naneozim.ai."))
            .flatMap(id -> id.getTags().stream())
            .toList();
    assertThat(tags)
        .as("이름·방·계정은 태그에 넣지 않는다")
        .extracting(Tag::getValue)
        .noneMatch(
            v ->
                v.contains("배터리")
                    || v.contains("010")
                    || v.equals(String.valueOf(tripId))
                    || v.equals(TripFixtures.publicId(tripId)));
  }

  @Test
  void AI_전송을_거절한_계정은_지금처럼_OFF다() throws Exception {
    mvc.perform(
            patch("/me/ai-preferences")
                .cookie(haram)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"channel\":\"TEXT\",\"enabled\":false,\"noticeVersion\":2}"))
        .andExpect(status().isOk());

    suggest(haram, "가상짐", true).andExpect(jsonPath("$.status").value("OFF"));

    assertThat(fake.calls()).isEmpty();
  }

  @Test
  void 월한도와_AI_OFF에서도_직접_등록한다() throws Exception {
    jdbc.update(
        "insert into ai_month values(date_trunc('month',now() at time zone 'Asia/Seoul'),30000) on conflict(month_start) do update set won=30000");
    try {
      for (boolean enabled : List.of(true, false)) {
        fake.setEnabled(enabled);
        for (int i = 0; i < 6; i++)
          suggest(haram, "가상짐", true).andExpect(jsonPath("$.status").value("OFF"));
        mvc.perform(
                post("/trips/{t}/items", TripFixtures.publicId(tripId))
                    .cookie(haram)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"category\":\"PERSONAL\",\"name\":\"가상짐\"}"))
            .andExpect(status().isCreated());
      }
      assertThat(fake.calls()).isEmpty();
    } finally {
      jdbc.update("delete from ai_month");
    }
  }

  @Test
  void 동시_중복_요청은_한_번만_보낸다() throws Exception {
    Callable<ResultActions> alias =
        () -> suggest(haram, "배터리 팩", true).andExpect(jsonPath("$.status").value("MATCHED"));
    Concurrent.atOnce(List.of(alias, alias, alias));
    fake.holdUntilCalls(2);
    Callable<ResultActions> call = () -> suggest(haram, "가상짐", true);
    Concurrent.atOnce(List.of(call, call));
    assertThat(fake.calls()).hasSize(1);
  }

  private long haramId() {
    return jdbc.queryForObject(
        "select user_id from member where trip_id = ? and name = '하람'", Long.class, tripId);
  }

  private void expectUnavailable(String status, String reason) throws Exception {
    suggest(haram, "배터리", true)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value(status))
        .andExpect(jsonPath("$.unavailableReason").value(reason))
        .andExpect(jsonPath("$.candidates").isEmpty());
  }

  @Test
  void 후보를_찾았거나_없다고_답했으면_이유를_주지_않는다() throws Exception {
    suggest(haram, "배터리 팩", true)
        .andExpect(jsonPath("$.status").value("MATCHED"))
        .andExpect(jsonPath("$.unavailableReason").doesNotExist());
    respondIds();
    suggest(haram, "배터리", true)
        .andExpect(jsonPath("$.status").value("NONE"))
        .andExpect(jsonPath("$.unavailableReason").doesNotExist());
    respondIds(powerBank);
    suggest(haram, "배터리", true)
        .andExpect(jsonPath("$.status").value("READY"))
        .andExpect(jsonPath("$.unavailableReason").doesNotExist());
  }

  @Test
  void 꺼_두면_OFF와_DISABLED다() throws Exception {
    fake.setEnabled(false);
    expectUnavailable("OFF", "DISABLED");
  }

  @Test
  void 전송을_거절했으면_OFF와_DECLINED이고_모델을_부르지_않는다() throws Exception {
    respondIds(powerBank);
    jdbc.update("update ai_preference set enabled = false where user_id = ?", haramId());
    expectUnavailable("OFF", "DECLINED");
    assertThat(fake.calls()).isEmpty();
  }

  @Test
  void 전송을_고르지_않았어도_OFF와_DECLINED이고_모델을_부르지_않는다() throws Exception {
    respondIds(powerBank);
    jdbc.update("delete from ai_preference where user_id = ?", haramId());
    expectUnavailable("OFF", "DECLINED");
    assertThat(fake.calls()).isEmpty();
  }

  @Test
  void 월_한도에_닿으면_OFF와_BUDGET이고_모델을_부르지_않는다() throws Exception {
    respondIds(powerBank);
    jdbc.update("delete from ai_month");
    jdbc.update(
        "insert into ai_month values (date_trunc('month', now() at time zone 'Asia/Seoul')::date, 30000)");
    try {
      expectUnavailable("OFF", "BUDGET");
      assertThat(fake.calls()).isEmpty();
    } finally {
      jdbc.update("delete from ai_month");
    }
  }

  @Test
  void 하루_30번째까지_찾고_31번째는_FAILED와_DAILY_LIMIT다() throws Exception {
    respondIds();
    jdbc.update(
        "insert into ai_daily values (?, (now() at time zone 'Asia/Seoul')::date, 'TEXT', 29)",
        haramId());
    suggest(haram, "배터리", true).andExpect(jsonPath("$.status").value("NONE"));
    expectUnavailable("FAILED", "DAILY_LIMIT");
    assertThat(fake.calls()).hasSize(1);
  }

  @Test
  void 시간_초과는_TIMEOUT이고_그_밖의_실패는_ERROR다() throws Exception {
    fake.failWith(ModelFailure.TIMEOUT);
    expectUnavailable("FAILED", "TIMEOUT");
    for (ModelFailure failure :
        List.of(ModelFailure.SERVER_ERROR, ModelFailure.TOO_MANY_REQUESTS, ModelFailure.REFUSAL)) {
      fake.failWith(failure);
      expectUnavailable("FAILED", "ERROR");
    }
    fake.respondWith("{\"ids\":\"잘못된 모양\"}");
    expectUnavailable("FAILED", "ERROR");
    // 여섯 번째: 분당 횟수는 하루 한도가 아니다
    expectUnavailable("FAILED", "ERROR");
    assertThat(fake.calls()).hasSize(5);
  }
}
