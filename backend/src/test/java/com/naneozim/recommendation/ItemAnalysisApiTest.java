package com.naneozim.recommendation;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.recommendation.infra.ModelFailure;
import com.naneozim.recommendation.infra.ResponsesRequest;
import com.naneozim.support.Concurrent;
import com.naneozim.support.FakeResponsesClient;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.LockWaits;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.sql.Connection;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 짐 자동 분석(S24, api.md 짐 자동 분석). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class ItemAnalysisApiTest {

  private static final AtomicLong KAKAO = new AtomicLong(2_439_500_000L);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired FakeResponsesClient fake;
  @Autowired DataSource dataSource;

  TripFixtures fixtures;
  long trip;
  long userId;
  long memberId;
  Cookie haram;
  long powerBank;
  long camera;

  @BeforeEach
  void setUp() throws Exception {
    fake.reset();
    jdbc.update("delete from ai_month");
    fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    long kakao = KAKAO.incrementAndGet();
    userId = fixtures.user(kakao);
    memberId = fixtures.member(trip, userId, "하람", Instant.now());
    haram = Sessions.login(mvc, kakao);
    consent(haram, true);
    powerBank = itemId("보조배터리");
    camera = itemId("카메라");
  }

  @AfterEach
  void clean() {
    jdbc.update("delete from ai_month");
  }

  // 사전 → 별칭 → 최근 결과 → AI

  @Test
  void 사전과_별칭에_있는_이름은_동의가_없어도_AI_없이_찾는다() throws Exception {
    consent(haram, false);

    analyze(haram, row("a", "보조배터리", 1), row("b", "배터리 팩", 1), row("c", "상의", 2))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rows[*].clientRowId", contains("a", "b", "c")))
        .andExpect(jsonPath("$.rows[*].status", everyItem(is("MATCHED"))))
        .andExpect(jsonPath("$.rows[1].catalogItem.catalogItemId").value(powerBank))
        .andExpect(jsonPath("$.rows[1].catalogItem.name").value("보조배터리"))
        .andExpect(jsonPath("$.rows[1].candidates").isEmpty())
        .andExpect(jsonPath("$.rows[1].unitWeightG").value(200))
        .andExpect(jsonPath("$.rows[1].weightSource").value("CATALOG"))
        .andExpect(jsonPath("$.rows[2].availability.CABIN.reasons").isEmpty());

    assertThat(fake.calls()).isEmpty();
    assertThat(dailyCalls()).isZero();
  }

  @Test
  void 배터리는_후보를_고르기_전에도_용량과_위탁_금지를_알린다() throws Exception {
    respond(answer(1, "180", powerBank, camera));

    analyze(haram, row("a", "배터리", 1))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rows[0].status").value("READY"))
        .andExpect(jsonPath("$.rows[0].catalogItem").isEmpty())
        .andExpect(jsonPath("$.rows[0].candidates[*].name", contains("보조배터리", "카메라")))
        .andExpect(jsonPath("$.rows[0].candidates[0].unitWeightG").value(200))
        .andExpect(jsonPath("$.rows[0].unitWeightG").value(180))
        .andExpect(jsonPath("$.rows[0].weightSource").value("AI"))
        .andExpect(jsonPath("$.rows[0].keepsDetail").value(false))
        .andExpect(jsonPath("$.rows[0].availability.CABIN.result").value("NEEDS_REVIEW"))
        .andExpect(jsonPath("$.rows[0].cautionItem.catalogItemId").value(powerBank))
        .andExpect(jsonPath("$.rows[0].availability.CHECKED.result").value("FORBIDDEN"))
        .andExpect(
            jsonPath("$.rows[0].availability.CHECKED.reasons[0].code").value("INVALID_LOCATION"))
        .andExpect(
            jsonPath("$.rows[0].availability.CABIN.reasons[0].code").value("CONDITION_REQUIRED"));

    assertThat(fake.calls()).hasSize(1);
    assertThat(fake.calls().getFirst().timeout()).isEqualTo(Duration.ofSeconds(6));
    assertThat(dailyCalls()).isEqualTo(1);
  }

  @Test
  void 무게만_돌아온_배터리와_후보_없이_주의_품목만_온_짐에_각각_규칙을_적용한다() throws Exception {
    respond(
        answer(1, "180"),
        "{\"no\":2,\"ids\":[],\"unitWeightG\":30,\"cautionItemId\":%d}".formatted(itemId("라이터")));
    analyze(haram, row("a", "배터리", 1), row("b", "불 붙이는 도구", 1))
        .andExpect(jsonPath("$.rows[0].candidates").isEmpty())
        .andExpect(jsonPath("$.rows[0].cautionItem.name").value("보조배터리"))
        .andExpect(jsonPath("$.rows[1].cautionItem.name").value("라이터"))
        .andExpect(
            jsonPath("$.rows[*].availability.CHECKED.result", contains("FORBIDDEN", "FORBIDDEN")));
  }

  @Test
  void 액세서리와_없는_번호와_일반_품목은_주의_품목으로_쓰지_않는다() throws Exception {
    String reply = "{\"no\":%d,\"ids\":[],\"unitWeightG\":50,\"cautionItemId\":%d}";
    respond(
        reply.formatted(1, powerBank), reply.formatted(2, 99999999), reply.formatted(3, camera));
    analyze(haram, row("a", "배터리 케이스", 1), row("b", "낯선 짐", 1), row("c", "촬영 장비", 1))
        .andExpect(jsonPath("$.rows[*].cautionItem").isEmpty())
        .andExpect(
            jsonPath("$.rows[*].availability.CHECKED.reasons[0].code", everyItem(is("UNMATCHED"))));
  }

  @Test
  void 최근에_분석한_이름은_다시_보내지_않는다() throws Exception {
    respond(answer(1, "180", powerBank));
    analyze(haram, row("a", "배터리", 1)).andExpect(jsonPath("$.rows[0].status").value("READY"));

    fake.failWith(ModelFailure.TIMEOUT);
    analyze(haram, row("b", " 배 터리 ", 1))
        .andExpect(jsonPath("$.rows[0].status").value("READY"))
        .andExpect(jsonPath("$.rows[0].unitWeightG").value(180))
        .andExpect(jsonPath("$.rows[0].candidates[*].name", contains("보조배터리")));

    assertThat(fake.calls()).hasSize(1);
    assertThat(dailyCalls()).isEqualTo(1);
  }

  @Test
  void 분석한_이름을_다른_사람과_함께_쓰거나_DB에_남기지_않는다() throws Exception {
    int shared = jdbc.queryForObject("select count(*) from catalog_suggestion", Integer.class);
    respond(answer(1, "180", powerBank));
    analyze(haram, row("a", "지민이 배터리", 1)).andExpect(jsonPath("$.rows[0].status").value("READY"));
    long kakao = KAKAO.incrementAndGet();
    fixtures.member(trip, fixtures.user(kakao), "민지", Instant.now());
    Cookie minji = Sessions.login(mvc, kakao);
    consent(minji, true);

    analyze(minji, row("a", "지민이 배터리", 1)).andExpect(jsonPath("$.rows[0].status").value("READY"));

    assertThat(fake.calls()).hasSize(2);
    assertThat(jdbc.queryForObject("select count(*) from catalog_suggestion", Integer.class))
        .isEqualTo(shared);
  }

  @Test
  void 후보가_없던_답은_다시_쓰지_않는다() throws Exception {
    respond(answer(1, "300"));
    analyze(haram, row("a", "가상짐", 1))
        .andExpect(jsonPath("$.rows[0].status").value("READY"))
        .andExpect(jsonPath("$.rows[0].candidates").isEmpty())
        .andExpect(jsonPath("$.rows[0].unitWeightG").value(300));
    respond(answer(1, "300", powerBank));
    analyze(haram, row("a", "가상짐", 1))
        .andExpect(jsonPath("$.rows[0].candidates[*].name", contains("보조배터리")));
    assertThat(fake.calls()).hasSize(2);
  }

  @Test
  void 품목_사전이_바뀌면_최근_결과를_쓰지_않는다() throws Exception {
    respond(answer(1, "180", powerBank));
    analyze(haram, row("a", "배터리", 1));
    jdbc.update("update catalog_item set name = '여분 카메라' where id = ?", camera);
    try {
      analyze(haram, row("a", "배터리", 1)).andExpect(jsonPath("$.rows[0].status").value("READY"));
      assertThat(fake.calls()).hasSize(2);
    } finally {
      jdbc.update("update catalog_item set name = '카메라' where id = ?", camera);
    }
  }

  // 일괄

  @Test
  void 여러_줄이면_모르는_이름만_모아_한_번_보내고_15초까지_기다린다() throws Exception {
    fake.respondBy(
        request ->
            rows(
                answer(numberOf(request, "가상짐"), "300"),
                answer(numberOf(request, "배터리"), "180", powerBank)));

    analyze(haram, row("a", "상의", 1), row("b", "배터리", 1), row("c", "가상짐", 1), row("d", "배 터리", 2))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rows[*].clientRowId", contains("a", "b", "c", "d")))
        .andExpect(jsonPath("$.rows[*].status", contains("MATCHED", "READY", "READY", "READY")))
        .andExpect(jsonPath("$.rows[*].unitWeightG", contains(200, 180, 300, 180)));

    assertThat(fake.calls()).hasSize(1);
    assertThat(fake.calls().getFirst().timeout()).isEqualTo(Duration.ofSeconds(15));
    assertThat(fake.calls().getFirst().request().input()).doesNotContain("이름: 상의");
    assertThat(dailyCalls()).as("외부 호출 한 번은 한 번으로 센다").isEqualTo(1);
  }

  @Test
  void 답에서_빠지거나_겹친_줄만_FAILED이고_나머지는_쓴다() throws Exception {
    respond(answer(1, "100"), answer(2, "200"), answer(2, "999"), answer(9, "1"));

    analyze(haram, row("a", "가상짐1", 1), row("b", "가상짐2", 1), row("c", "가상짐3", 1))
        .andExpect(jsonPath("$.rows[*].status", contains("READY", "FAILED", "FAILED")))
        .andExpect(jsonPath("$.rows[0].unitWeightG").value(100))
        .andExpect(jsonPath("$.rows[1].weightSource").value("UNKNOWN"));
  }

  // 모델 답 검증

  @Test
  void 목록_밖_번호와_중복과_넷째부터는_버린다() throws Exception {
    respond(
        answer(1, "180", 99_999_999L, powerBank, powerBank, camera, itemId("지갑"), itemId("우산")));

    analyze(haram, row("a", "배터리", 1))
        .andExpect(jsonPath("$.rows[0].candidates[*].name", contains("보조배터리", "카메라", "지갑")));
  }

  @ParameterizedTest
  @ValueSource(strings = {"null", "0", "-5", "100001"})
  void 믿을_수_없는_예상_무게는_버리고_직접_입력하게_한다(String weight) throws Exception {
    respond(answer(1, weight));

    analyze(haram, row("a", "가상짐", 1))
        .andExpect(jsonPath("$.rows[0].status").value("NONE"))
        .andExpect(jsonPath("$.rows[0].unitWeightG").isEmpty())
        .andExpect(jsonPath("$.rows[0].weightSource").value("UNKNOWN"));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"rows\":null}",
        "{\"rows\":[null]}",
        "{\"rows\":[{\"no\":1,\"ids\":null,\"unitWeightG\":10}]}",
        "{\"rows\":[{\"no\":1,\"ids\":\"x\",\"unitWeightG\":10}]}",
        "모양이 틀린 답"
      })
  void 답의_형식이_틀리면_FAILED이고_다시_시도할_수_있다(String output) throws Exception {
    fake.respondWith(output);
    analyze(haram, row("a", "가상짐", 1))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rows[0].status").value("FAILED"));

    respond(answer(1, "300"));
    analyze(haram, row("a", "가상짐", 1)).andExpect(jsonPath("$.rows[0].status").value("READY"));
  }

  @ParameterizedTest
  @EnumSource(names = {"TIMEOUT", "SERVER_ERROR", "TOO_MANY_REQUESTS", "INCOMPLETE", "REFUSAL"})
  void 외부가_실패하면_FAILED이고_사전으로_찾은_줄은_그대로_준다(ModelFailure failure) throws Exception {
    fake.failWith(failure);

    analyze(haram, row("a", "보조배터리", 1), row("b", "가상짐", 1))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rows[*].status", contains("MATCHED", "FAILED")))
        .andExpect(
            jsonPath("$.rows[1].unavailableReason")
                .value(failure == ModelFailure.TIMEOUT ? "TIMEOUT" : "ERROR"));
    assertThat(fake.calls()).as("자동으로 다시 시도하지 않는다").hasSize(1);
  }

  // 보내지 않는 때

  @Test
  void 고르지_않았거나_거절했으면_보내지_않고_CONSENT_REQUIRED다() throws Exception {
    consent(haram, false);
    analyze(haram, row("a", "가상짐", 1))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rows[0].status").value("CONSENT_REQUIRED"))
        .andExpect(jsonPath("$.rows[0].weightSource").value("UNKNOWN"));
    jdbc.update("delete from ai_preference where user_id = ?", userId);
    analyze(haram, row("a", "가상짐", 1))
        .andExpect(jsonPath("$.rows[0].status").value("CONSENT_REQUIRED"));

    assertThat(fake.calls()).isEmpty();
    assertThat(dailyCalls()).isZero();
    create(haram, "가상짐").andExpect(status().isCreated());
  }

  /** 동의를 본 뒤 보내기 직전에 거절한 경우. 보내기 직전의 재확인(AiBudget)이 막는다. */
  @Test
  void 분석하는_사이_거절하면_보내지_않고_CONSENT_REQUIRED다() throws Exception {
    ExecutorService pool = Executors.newSingleThreadExecutor();
    try (Connection refusing = dataSource.getConnection()) {
      refusing.setAutoCommit(false);
      try {
        LockWaits.run(
            refusing, "select id from app_user where id = " + userId + " for no key update");
        LockWaits.run(
            refusing, "update ai_preference set enabled = false where user_id = " + userId);
        Future<String> analysis = pool.submit(() -> body(analyze(haram, row("a", "가상짐", 1))));
        LockWaits.await(jdbc, 1);
        refusing.commit();

        assertThat(JsonPath.<String>read(analysis.get(20, TimeUnit.SECONDS), "$.rows[0].status"))
            .isEqualTo("CONSENT_REQUIRED");
      } finally {
        refusing.rollback();
      }
    } finally {
      pool.shutdownNow();
    }
    assertThat(fake.calls()).isEmpty();
    assertThat(dailyCalls()).isZero();
  }

  @Test
  void 거절하면_최근_결과도_쓰지_않고_다시_허용하면_새로_보낸다() throws Exception {
    respond(answer(1, "180", powerBank));
    analyze(haram, row("a", "배터리", 1)).andExpect(jsonPath("$.rows[0].status").value("READY"));

    consent(haram, false);
    analyze(haram, row("a", "배터리", 1), row("b", "상의", 1))
        .andExpect(jsonPath("$.rows[*].status", contains("CONSENT_REQUIRED", "MATCHED")))
        .andExpect(jsonPath("$.rows[0].unavailableReason").value("DECLINED"))
        .andExpect(jsonPath("$.rows[1].unavailableReason").doesNotExist());
    assertThat(fake.calls()).hasSize(1);

    consent(haram, true);
    analyze(haram, row("a", "배터리", 1)).andExpect(jsonPath("$.rows[0].status").value("READY"));
    assertThat(fake.calls()).hasSize(2);
  }

  @Test
  void AI를_꺼_뒀거나_월_한도에_닿으면_보내지_않고_OFF다() throws Exception {
    fake.setEnabled(false);
    consent(haram, false);
    analyze(haram, row("a", "가상짐", 1))
        .andExpect(jsonPath("$.rows[0].status").value("OFF"))
        .andExpect(jsonPath("$.rows[0].unavailableReason").value("DISABLED"));

    fake.setEnabled(true);
    consent(haram, true);
    jdbc.update(
        "insert into ai_month values(date_trunc('month', now() at time zone 'Asia/Seoul'), 30000)");
    analyze(haram, row("a", "가상짐", 1), row("b", "상의", 1))
        .andExpect(jsonPath("$.rows[*].status", contains("OFF", "MATCHED")))
        .andExpect(jsonPath("$.rows[0].unavailableReason").value("BUDGET"));
    assertThat(fake.calls()).isEmpty();
    create(haram, "가상짐").andExpect(status().isCreated());
  }

  @Test
  void 하루_30번을_다_쓰면_LIMITED이고_사전과_최근_결과는_그대로_준다() throws Exception {
    respond(answer(1, "180", powerBank));
    analyze(haram, row("a", "배터리", 1)).andExpect(jsonPath("$.rows[0].status").value("READY"));
    jdbc.update("update ai_daily set calls = 30 where user_id = ?", userId);

    analyze(haram, row("a", "가상짐", 1), row("b", "배터리", 1), row("c", "상의", 1))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rows[*].status", contains("LIMITED", "READY", "MATCHED")))
        .andExpect(jsonPath("$.rows[0].unavailableReason").value("DAILY_LIMIT"))
        .andExpect(jsonPath("$.rows[1].unavailableReason").doesNotExist());

    assertThat(fake.calls()).hasSize(1);
    assertThat(dailyCalls()).isEqualTo(30);
    create(haram, "가상짐").andExpect(status().isCreated());
  }

  @Test
  void 일분에_여섯_번째는_오늘_한도가_아니라_FAILED다() throws Exception {
    fake.failWith(ModelFailure.TIMEOUT);
    for (int i = 0; i < 6; i++) {
      analyze(haram, row("a", "가상짐" + i, 1))
          .andExpect(jsonPath("$.rows[0].status").value("FAILED"));
    }
    assertThat(fake.calls()).hasSize(5);
  }

  // 이름

  @Test
  void 연락처는_지우고_보내고_수치는_남기며_이름과_답을_로그에_남기지_않는다(CapturedOutput output) throws Exception {
    respond(answer(1, "4321", powerBank));

    analyze(haram, row("a", "비밀팩 99Wh 01012345678", 1))
        .andExpect(jsonPath("$.rows[0].status").value("READY"))
        .andExpect(jsonPath("$.rows[0].keepsDetail").value(true));

    assertThat(fake.calls().getFirst().request().input())
        .contains("비밀팩 99Wh")
        .doesNotContain("010")
        .doesNotContain("5678");
    assertThat(output.getAll()).doesNotContain("비밀팩").doesNotContain("4321");
  }

  @Test
  void 용량만_다른_이름은_수치까지_보내_따로_분석한다() throws Exception {
    respond(answer(1, "180", powerBank), answer(2, "360", powerBank));

    analyze(haram, row("a", "배터리 10000mAh", 1), row("b", "배터리 20000mAh", 1))
        .andExpect(jsonPath("$.rows[*].status", contains("READY", "READY")))
        .andExpect(jsonPath("$.rows[*].unitWeightG", contains(180, 360)));
    analyze(haram, row("a", "배터리 20000 mAh", 1))
        .andExpect(jsonPath("$.rows[0].unitWeightG").value(360));

    assertThat(fake.calls()).hasSize(1);
    assertThat(fake.calls().getFirst().request().input())
        .contains("1) 배터리 10000mAh")
        .contains("2) 배터리 20000mAh");
  }

  @Test
  void 용량과_전화번호가_함께_있으면_전화번호만_지운다() throws Exception {
    respond(answer(1, "180", powerBank));

    analyze(haram, row("a", "10000mAh 01012345678", 1))
        .andExpect(jsonPath("$.rows[0].status").value("READY"));

    assertThat(fake.calls().getFirst().request().input().lines()).contains("1) 10000mAh");
  }

  @Test
  void 지운_뒤_빈_이름은_보내지_않고_NONE이다() throws Exception {
    analyze(haram, row("a", "01012345678", 1))
        .andExpect(jsonPath("$.rows[0].status").value("NONE"));
    assertThat(fake.calls()).isEmpty();
  }

  // 동시 요청

  @Test
  void 같은_이름을_동시에_보내면_외부로_한_번만_보내고_모두_같은_결과를_받는다() throws Exception {
    respond(answer(1, "300"));
    fake.holdUntilCalls(2); // 두 번째 호출이 없으면 5초 뒤에 답한다
    Callable<String> single = () -> body(analyze(haram, row("a", "가상짐", 1)));
    Callable<String> batch = () -> body(analyze(haram, row("a", "가상짐", 1), row("b", "상의", 1)));

    List<String> bodies = Concurrent.atOnce(List.of(single, single, batch));

    assertThat(fake.calls()).hasSize(1);
    assertThat(dailyCalls()).isEqualTo(1);
    assertThat(bodies)
        .allSatisfy(
            json -> {
              assertThat(JsonPath.<String>read(json, "$.rows[0].status")).isEqualTo("READY");
              assertThat(JsonPath.<Integer>read(json, "$.rows[0].unitWeightG")).isEqualTo(300);
            });
  }

  @Test
  void 겹치는_일괄을_동시에_보내면_겹친_이름은_한_번만_보낸다() throws Exception {
    fake.respondBy(
        request ->
            rows(
                request
                    .input()
                    .lines()
                    .filter(line -> line.matches("\\d+\\) .*"))
                    .map(line -> answer(Integer.parseInt(line.split("\\)")[0]), "300"))
                    .toArray(String[]::new)));
    fake.holdUntilCalls(2);

    List<String> bodies =
        Concurrent.atOnce(
            List.<Callable<String>>of(
                () -> body(analyze(haram, row("a", "가상가", 1), row("b", "가상나", 1))),
                () -> body(analyze(haram, row("a", "가상나", 1), row("b", "가상다", 1)))));

    assertThat(bodies)
        .allSatisfy(
            json ->
                assertThat(JsonPath.<List<String>>read(json, "$.rows[*].status"))
                    .containsExactly("READY", "READY"));
    assertThat(
            fake.calls().stream()
                .flatMap(call -> call.request().input().lines())
                .filter(line -> line.endsWith(") 가상나")))
        .hasSize(1);
    assertThat(fake.calls()).hasSize(2);
  }

  @Test
  void 앞_요청이_실패하면_기다리던_요청도_제한_시간을_채우지_않고_FAILED다() throws Exception {
    fake.failWith(ModelFailure.TIMEOUT);
    fake.holdUntilCalls(2); // 5초 뒤에 실패한다. 일괄이 기다리는 시간은 15초다
    Callable<String> batch = () -> body(analyze(haram, row("a", "가상짐", 1), row("b", "상의", 1)));
    long start = System.nanoTime();

    List<String> bodies = Concurrent.atOnce(List.of(batch, batch));

    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(10));
    assertThat(fake.calls()).hasSize(1);
    assertThat(bodies)
        .allSatisfy(
            json ->
                assertThat(JsonPath.<List<String>>read(json, "$.rows[*].status"))
                    .containsExactly("FAILED", "MATCHED"));
  }

  private record Timed(String status, Duration took) {}

  private Callable<Timed> timed(Cookie session, String name) {
    return () -> {
      long start = System.nanoTime();
      String json = body(analyze(session, row("a", name, 1)));
      return new Timed(
          JsonPath.read(json, "$.rows[0].status"), Duration.ofNanos(System.nanoTime() - start));
    };
  }

  @Test
  void 한_계정이_같은_이름을_많이_보내면_다섯까지만_기다리고_나머지는_바로_FAILED다() throws Exception {
    respond(answer(1, "300", powerBank));
    long kakao = KAKAO.incrementAndGet();
    fixtures.member(trip, fixtures.user(kakao), "민지", Instant.now());
    Cookie minji = Sessions.login(mvc, kakao);
    consent(minji, true);
    fake.holdUntilCalls(3); // 계정마다 한 번씩만 불러 둘 다 5초 뒤에 답한다
    List<Callable<Timed>> requests = new ArrayList<>();
    requests.addAll(Collections.nCopies(8, timed(haram, "가상짐")));
    requests.addAll(Collections.nCopies(5, timed(minji, "가상짐")));

    List<Timed> results = Concurrent.atOnce(requests);

    List<Timed> mine = results.subList(0, 8);
    assertThat(mine).filteredOn(r -> r.status().equals("READY")).as("부른 하나와 기다린 다섯").hasSize(6);
    assertThat(mine)
        .filteredOn(r -> r.status().equals("FAILED"))
        .hasSize(2)
        .allSatisfy(r -> assertThat(r.took()).isLessThan(Duration.ofSeconds(3)));
    assertThat(results.subList(8, 13)).as("다른 계정").allMatch(r -> r.status().equals("READY"));
    assertThat(fake.calls()).hasSize(2);
  }

  /** 앞의 분석이 실패하거나 기다리던 요청이 제한 시간을 넘겨도 자리가 돌아와야 한다. */
  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void 기다리던_요청이_실패로_끝나도_다음에_다시_기다릴_수_있다(boolean waitersTimeOut) throws Exception {
    fake.failWith(ModelFailure.TIMEOUT);
    fake.holdUntilCalls(2);
    if (waitersTimeOut) {
      fake.respondBy(
          request -> {
            try {
              Thread.sleep(2_500); // 앞의 5초와 더해 한 줄의 6초를 넘긴다
            } catch (InterruptedException e) {
              Thread.currentThread().interrupt();
            }
            return "모양이 틀린 답";
          });
    }
    assertThat(Concurrent.atOnce(Collections.nCopies(6, timed(haram, "가상짐"))))
        .allMatch(r -> r.status().equals("FAILED"));
    assertThat(fake.calls()).hasSize(1);

    fake.reset();
    respond(answer(1, "300", powerBank));
    fake.holdUntilCalls(2);
    assertThat(Concurrent.atOnce(Collections.nCopies(6, timed(haram, "가상짐"))))
        .allMatch(r -> r.status().equals("READY"));
    assertThat(fake.calls()).hasSize(1);
  }

  // 반입 판정

  @Test
  void 다른_멤버의_비공개_짐은_판정에_드러나지_않고_그_ID를_빼_달라고_해도_없는_ID와_같다() throws Exception {
    create(haram, "보조배터리").andExpect(status().isCreated());
    String before = body(analyze(haram, row("a", "보조배터리", 1)));
    long kakao = KAKAO.incrementAndGet();
    fixtures.member(trip, fixtures.user(kakao), "민지", Instant.now());
    Cookie minji = Sessions.login(mvc, kakao);
    long hers =
        ((Number)
                JsonPath.read(
                    body(create(minji, "보조배터리").andExpect(jsonPath("$.visible").value(false))),
                    "$.id"))
            .longValue();
    jdbc.update("update item set quantity = 2 where id = ?", hers);

    assertThat(JsonPath.<String>read(before, "$.rows[0].availability.CABIN.result"))
        .isEqualTo("NEEDS_REVIEW");
    assertThat(body(analyze(haram, row("a", "보조배터리", 1)))).isEqualTo(before);
    String excluding =
        "{\"clientRowId\":\"a\",\"name\":\"보조배터리\",\"quantity\":1,\"excludeItemId\":%d}";
    assertThat(body(analyze(haram, excluding.formatted(hers))))
        .isEqualTo(body(analyze(haram, excluding.formatted(Long.MAX_VALUE))))
        .isEqualTo(before);
  }

  @Test
  void 같은_품목은_내_짐과_이_요청의_다른_줄까지_합쳐_판정하고_고치는_짐은_뺀다() throws Exception {
    long mine = ((Number) JsonPath.read(body(create(haram, "보조배터리")), "$.id")).longValue();

    analyze(haram, row("a", "보조배터리", 1))
        .andExpect(jsonPath("$.rows[0].availability.CABIN.result").value("NEEDS_REVIEW"))
        .andExpect(jsonPath("$.rows[0].availability.CHECKED.result").value("FORBIDDEN"))
        .andExpect(jsonPath("$.rows[0].availability.CHECKED.sourceUrl").isNotEmpty());
    analyze(haram, row("a", "보조배터리", 1), row("b", "배터리 팩", 1))
        .andExpect(
            jsonPath("$.rows[*].availability.CABIN.result", contains("FORBIDDEN", "FORBIDDEN")));
    analyze(
            haram,
            "{\"clientRowId\":\"a\",\"name\":\"보조배터리\",\"quantity\":2,\"excludeItemId\":%d}"
                .formatted(mine))
        .andExpect(jsonPath("$.rows[0].availability.CABIN.result").value("NEEDS_REVIEW"));
  }

  @Test
  void 항공편_없음이면_판정하지_않는다() throws Exception {
    mvc.perform(
            put("/trips/{t}/me/baggage", publicId(trip))
                .cookie(haram)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"noFlight\":true}"))
        .andExpect(status().isOk());

    analyze(haram, row("a", "보조배터리", 1))
        .andExpect(jsonPath("$.rows[0].status").value("MATCHED"))
        .andExpect(jsonPath("$.rows[0].availability").isEmpty());

    respond(answer(1, "180"));
    analyze(haram, row("a", "배터리", 1))
        .andExpect(jsonPath("$.rows[0].cautionItem").doesNotExist())
        .andExpect(jsonPath("$.rows[0].availability").isEmpty());
  }

  @Test
  void 분석하는_사이_방을_나갔으면_404다() throws Exception {
    fake.respondBy(
        request -> {
          jdbc.update("update member set left_at = now() where id = ?", memberId);
          return rows(answer(1, "300"));
        });

    analyze(haram, row("a", "가상짐", 1))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
  }

  // 오류

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{}",
        "{\"rows\":[]}",
        "{\"rows\":[null]}",
        "{\"rows\":[{\"clientRowId\":\"a\",\"name\":\"  \",\"quantity\":1}]}",
        "{\"rows\":[{\"clientRowId\":\"a\",\"name\":\"가나다라마바사아자차카타파하가나다라마바사\",\"quantity\":1}]}",
        "{\"rows\":[{\"clientRowId\":\"a\",\"name\":\"가\\u0000나\",\"quantity\":1}]}",
        "{\"rows\":[{\"clientRowId\":\"a\",\"name\":\"가상짐\",\"quantity\":0}]}",
        "{\"rows\":[{\"clientRowId\":\"a\",\"name\":\"가상짐\"}]}",
        "{\"rows\":[{\"clientRowId\":\"\",\"name\":\"가상짐\",\"quantity\":1}]}",
        "{\"rows\":[{\"name\":\"가상짐\",\"quantity\":1}]}",
        "{\"rows\":[{\"clientRowId\":\"a\",\"name\":\"가상짐\",\"quantity\":1},"
            + "{\"clientRowId\":\"a\",\"name\":\"상의\",\"quantity\":1}]}"
      })
  void 입력이_규칙에_맞지_않으면_400이고_보내지_않는다(String json) throws Exception {
    send(haram, json)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    assertThat(fake.calls()).isEmpty();
  }

  @Test
  void 스무_줄까지_받고_스물한_줄은_400이다() throws Exception {
    String[] rows = new String[21];
    for (int i = 0; i < rows.length; i++) {
      rows[i] = row("r" + i, "상의", 1);
    }
    analyze(haram, java.util.Arrays.copyOf(rows, 20)).andExpect(status().isOk());
    analyze(haram, rows).andExpect(status().isBadRequest());
  }

  @Test
  void 멤버가_아니면_404_로그인이_없으면_401_CSRF가_없으면_403이다() throws Exception {
    Cookie outsider = Sessions.login(mvc, KAKAO.incrementAndGet());
    analyze(outsider, row("a", "상의", 1))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
    String json = "{\"rows\":[" + row("a", "상의", 1) + "]}";
    mvc.perform(
            post("/trips/{t}/item-analyses", publicId(trip))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json))
        .andExpect(status().isUnauthorized());
    mvc.perform(
            post("/trips/{t}/item-analyses", publicId(trip))
                .cookie(haram)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json))
        .andExpect(status().isForbidden());
  }

  // 도우미

  private static String row(String id, String name, int quantity) {
    return "{\"clientRowId\":\"%s\",\"name\":\"%s\",\"quantity\":%d}".formatted(id, name, quantity);
  }

  private ResultActions analyze(Cookie session, String... rows) throws Exception {
    return send(session, "{\"rows\":[" + String.join(",", rows) + "]}");
  }

  private ResultActions send(Cookie session, String json) throws Exception {
    return mvc.perform(
        post("/trips/{t}/item-analyses", publicId(trip))
            .cookie(session)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(json));
  }

  private ResultActions create(Cookie session, String name) throws Exception {
    return mvc.perform(
        post("/trips/{t}/items", publicId(trip))
            .cookie(session)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"category\":\"PERSONAL\",\"name\":\"%s\"}".formatted(name)));
  }

  private void consent(Cookie session, boolean enabled) throws Exception {
    mvc.perform(
            patch("/me/ai-preferences")
                .cookie(session)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"channel\":\"TEXT\",\"enabled\":%s,\"noticeVersion\":2}".formatted(enabled)))
        .andExpect(status().isOk());
  }

  private static String body(ResultActions result) throws Exception {
    return result.andReturn().getResponse().getContentAsString();
  }

  private void respond(String... answers) {
    fake.respondWith(rows(answers));
  }

  private static String rows(String... answers) {
    return "{\"rows\":[" + String.join(",", answers) + "]}";
  }

  private static String answer(int no, String weight, long... ids) {
    return "{\"no\":%d,\"ids\":%s,\"unitWeightG\":%s}"
        .formatted(no, java.util.Arrays.toString(ids), weight);
  }

  /** 보낸 글의 '번호) 이름'에서 그 이름의 번호. */
  private static int numberOf(ResponsesRequest request, String name) {
    return request
        .input()
        .lines()
        .filter(line -> line.endsWith(") " + name))
        .map(line -> Integer.parseInt(line.substring(0, line.indexOf(')'))))
        .findFirst()
        .orElseThrow();
  }

  private long itemId(String name) {
    return jdbc.queryForObject("select id from catalog_item where name = ?", Long.class, name);
  }

  private int dailyCalls() {
    return jdbc.queryForObject(
        "select coalesce(sum(calls), 0) from ai_daily where user_id = ?", Integer.class, userId);
  }
}
