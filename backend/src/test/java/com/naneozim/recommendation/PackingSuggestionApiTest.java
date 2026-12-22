package com.naneozim.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.recommendation.application.Attempt;
import com.naneozim.recommendation.infra.ModelFailure;
import com.naneozim.support.FakeResponsesClient;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.Cookie;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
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

// 처음 짐 고르기 제안(api.md 처음 짐 고르기, S5, NT98~NT100). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class PackingSuggestionApiTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(1_000_098_000);
  private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Seoul"));

  /** 다음 해 6월: 오늘이 언제든 지난 날짜가 아니고 출발 월은 6이다. */
  private static final LocalDate JUNE = LocalDate.of(TODAY.getYear() + 1, 6, 10);

  private static final List<String> DEFAULT_ONLY =
      List.of("상비약", "멀티탭", "물티슈", "지퍼백", "멀티 어댑터", "여권", "휴대폰 충전기", "지갑");

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired FakeResponsesClient fake;
  @Autowired MeterRegistry meters;

  @BeforeEach
  void setUp() {
    fake.reset();
    // 실시간으로 만든 캐시만 지운다. 미리 만든 여행지(SEEDED)는 건드리지 않는다
    jdbc.update(
        "delete from destination_profile where source = 'GENERATED'"
            + " and destination_key in ('오키나와', '가상섬', 'ㅁㄴㅇㄹ')");
  }

  @Test
  @DisplayName("NT98 오키나와 6월은 기본 공용·필수 짐 다음에 모기 기피제·돗자리를 추천 짐으로 준다")
  void 여행지를_알면_READY와_기본_짐_다음_추천_짐을_준다() throws Exception {
    // 오키나와는 미리 만든 여행지(V14)라 저장된 태그를 쓴다

    suggest(login(), body("오키나와", "INTERNATIONAL", JUNE, JUNE.plusDays(3), null))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("READY"))
        .andExpect(
            jsonPath("$.items[*].name")
                .value(
                    Matchers.contains(
                        "상비약", "멀티탭", "물티슈", "지퍼백", "멀티 어댑터", "모기 기피제", "돗자리", "여권", "휴대폰 충전기",
                        "지갑")))
        .andExpect(
            jsonPath("$.items[*].recommended")
                .value(
                    Matchers.contains(
                        false, false, false, false, false, true, true, false, false, false)))
        .andExpect(jsonPath("$.items[5].category").value("SHARED"))
        .andExpect(jsonPath("$.items[5].quantity").value(1))
        .andExpect(jsonPath("$.items[5].carriageCaution").value(false))
        .andExpect(jsonPath("$.items[5].catalogItemId").isNumber())
        // 추천 이유는 응답에 없다(log 12/21 처음 짐 고르기 API)
        .andExpect(jsonPath("$.items[5].reason").doesNotExist());

    assertThat(fake.calls()).as("미리 만든 여행지는 AI를 부르지 않는다").isEmpty();
  }

  @Test
  void 같은_목적지_노선_출발_월은_저장한_태그를_다시_쓰고_모델을_부르지_않는다() throws Exception {
    fake.respondWith("{\"known\":true,\"destinationTags\":[],\"monthTags\":[\"MOSQUITO\"]}");
    Cookie session = login();
    suggest(session, body("가상섬", "INTERNATIONAL", JUNE, JUNE.plusDays(1), null))
        .andExpect(jsonPath("$.status").value("READY"));
    assertThat(fake.calls().getFirst().timeout()).isEqualTo(Attempt.FIRST.timeout());
    assertThat(fake.calls().getFirst().request().input())
        .as("목적지·노선·출발 월만 보낸다")
        .contains("가상섬", "6");

    fake.failWith(ModelFailure.TIMEOUT);
    suggest(session, body(" 가상 섬 ", "INTERNATIONAL", JUNE.plusDays(5), JUNE.plusDays(9), true))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("READY"))
        .andExpect(
            jsonPath("$.items[?(@.recommended == true)].name").value(Matchers.contains("모기 기피제")));
    assertThat(fake.calls()).hasSize(1);
  }

  @Test
  @DisplayName("NT99 시간 초과면 FAILED와 기본 짐만, 다시 불러오기는 8초를 기다린다")
  void 실패하면_FAILED와_기본_짐만_주고_다시_불러오기는_8초를_기다린다() throws Exception {
    fake.failWith(ModelFailure.TIMEOUT);
    Cookie session = login();

    expectDefaultOnly(
        suggest(session, body("가상섬", "INTERNATIONAL", JUNE, JUNE.plusDays(3), null)), "FAILED");
    expectDefaultOnly(
        suggest(session, body("가상섬", "INTERNATIONAL", JUNE, JUNE.plusDays(3), true)), "FAILED");

    assertThat(fake.calls())
        .extracting(FakeResponsesClient.Call::timeout)
        .containsExactly(Attempt.FIRST.timeout(), Attempt.RETRY.timeout());
    assertThat(
            jdbc.queryForObject(
                "select count(*) from destination_profile where destination_key = '가상섬'",
                Integer.class))
        .as("실패는 저장하지 않아 다시 불러오면 새로 부른다")
        .isZero();
  }

  @Test
  void 외부_오류와_읽을_수_없는_답도_FAILED다() throws Exception {
    Cookie session = login();
    fake.failWith(ModelFailure.SERVER_ERROR);
    expectDefaultOnly(
        suggest(session, body("가상섬", "INTERNATIONAL", JUNE, JUNE.plusDays(3), false)), "FAILED");

    fake.respondWith("{\"known\":true}");
    expectDefaultOnly(
        suggest(session, body("가상섬", "INTERNATIONAL", JUNE, JUNE.plusDays(3), true)), "FAILED");
  }

  @Test
  @DisplayName("NT100 장소가 아닌 글자를 넣으면 NONE과 기본 짐만 준다")
  void 여행지를_모르면_NONE과_기본_짐만_준다() throws Exception {
    fake.respondWith("{\"known\":false,\"destinationTags\":[],\"monthTags\":[]}");

    expectDefaultOnly(
        suggest(login(), body("ㅁㄴㅇㄹ", "INTERNATIONAL", JUNE, JUNE.plusDays(3), null)), "NONE");
  }

  @Test
  void 알아본_여행지라도_태그가_0개면_NONE이다() throws Exception {
    fake.respondWith("{\"known\":true,\"destinationTags\":[],\"monthTags\":[]}");

    expectDefaultOnly(
        suggest(login(), body("가상섬", "INTERNATIONAL", JUNE, JUNE.plusDays(3), null)), "NONE");
  }

  @Test
  void 추천_기능을_꺼_두면_OFF와_기본_짐만_준다() throws Exception {
    fake.setEnabled(false);

    expectDefaultOnly(
        suggest(login(), body("가상섬", "INTERNATIONAL", JUNE, JUNE.plusDays(3), null)), "OFF");
    assertThat(fake.calls()).isEmpty();
  }

  @Test
  void 국내_당일치기는_국내_기본_짐을_준다() throws Exception {
    fake.setEnabled(false);

    suggest(login(), body("강릉", "DOMESTIC", TODAY, TODAY, null))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$.items[*].name")
                .value(Matchers.contains("상비약", "멀티탭", "물티슈", "지퍼백", "신분증", "휴대폰 충전기", "지갑")));
  }

  @Test
  void 로그인하지_않으면_401이다() throws Exception {
    mvc.perform(
            post("/packing-suggestions")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("오키나와", "INTERNATIONAL", JUNE, JUNE.plusDays(3), null)))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    assertThat(fake.calls()).isEmpty();
  }

  @Test
  void 방_만들기와_같은_입력_규칙을_어기면_400이고_모델을_부르지_않는다() throws Exception {
    Cookie session = login();
    expect400(
        session,
        body("오키나와", "INTERNATIONAL", JUNE, JUNE.minusDays(1), null),
        "종료일은 출발일과 같거나 뒤여야 해요.");
    expect400(
        session,
        body("오키나와", "INTERNATIONAL", TODAY.minusDays(1), TODAY, null),
        "지난 날짜는 출발일로 고를 수 없어요.");
    expect400(session, body("   ", "INTERNATIONAL", JUNE, JUNE, null), "입력한 내용을 다시 확인해 주세요.");
    expect400(
        session, body("가".repeat(21), "INTERNATIONAL", JUNE, JUNE, null), "입력한 내용을 다시 확인해 주세요.");
    expect400(
        session,
        "{\"destination\":\"오키나와\",\"startDate\":\"%s\",\"endDate\":\"%s\"}".formatted(JUNE, JUNE),
        "입력한 내용을 다시 확인해 주세요.");
    expect400(
        session,
        "{\"destination\":\"오키나와\",\"route\":\"SPACE\",\"startDate\":\"%s\",\"endDate\":\"%s\"}"
            .formatted(JUNE, JUNE),
        "입력한 내용을 다시 확인해 주세요.");
    assertThat(fake.calls()).isEmpty();
  }

  private void expect400(Cookie session, String body, String message) throws Exception {
    suggest(session, body)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.message").value(message));
  }

  private static void expectDefaultOnly(ResultActions result, String status) throws Exception {
    result
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value(status))
        .andExpect(jsonPath("$.items[*].name").value(Matchers.contains(DEFAULT_ONLY.toArray())))
        .andExpect(jsonPath("$.items[?(@.recommended == true)]").isEmpty());
  }

  @Test
  void 응답마다_추천_출처를_센다() throws Exception {
    Cookie session = login();
    Map<String, Double> before = sources();

    // 미리 만든 여행지(검토함) → 모델이 새로 만든 것 → 그 저장 결과(검토 전)
    suggest(session, body("오키나와", "INTERNATIONAL", JUNE, JUNE.plusDays(1), null))
        .andExpect(jsonPath("$.status").value("READY"));
    fake.respondWith("{\"known\":true,\"destinationTags\":[],\"monthTags\":[\"MOSQUITO\"]}");
    suggest(session, body("가상섬", "INTERNATIONAL", JUNE, JUNE.plusDays(1), null))
        .andExpect(jsonPath("$.status").value("READY"));
    suggest(session, body("가상섬", "INTERNATIONAL", JUNE, JUNE.plusDays(1), null))
        .andExpect(jsonPath("$.status").value("READY"));
    fake.respondWith("{\"known\":false,\"destinationTags\":[],\"monthTags\":[]}");
    suggest(session, body("ㅁㄴㅇㄹ", "INTERNATIONAL", JUNE, JUNE.plusDays(1), null))
        .andExpect(jsonPath("$.status").value("NONE"));
    fake.failWith(ModelFailure.TIMEOUT);
    suggest(session, body("오키나와", "DOMESTIC", JUNE, JUNE.plusDays(1), null))
        .andExpect(jsonPath("$.status").value("FAILED"));

    Map<String, Double> after = sources();
    assertThat(after.keySet()).containsExactlyInAnyOrder(SOURCES.toArray(String[]::new));
    for (String source : SOURCES) {
      double expected = source.equals("OFF") ? 0 : 1;
      assertThat(after.get(source) - before.get(source)).as(source).isEqualTo(expected);
    }
    assertThat(meters.find("naneozim.ai.packing.suggestions").meters())
        .as("태그에는 출처만 있고 목적지·사용자는 없다")
        .allSatisfy(
            m ->
                assertThat(m.getId().getTags())
                    .extracting(io.micrometer.core.instrument.Tag::getKey)
                    .containsExactly("source"));
  }

  private static final List<String> SOURCES =
      List.of("REVIEWED", "CACHED", "GENERATED", "NONE", "FAILED", "OFF");

  private Map<String, Double> sources() {
    Map<String, Double> counts = new java.util.HashMap<>();
    for (String source : SOURCES) {
      counts.put(
          source, meters.counter("naneozim.ai.packing.suggestions", "source", source).count());
    }
    return counts;
  }

  private ResultActions suggest(Cookie session, String body) throws Exception {
    return mvc.perform(
        post("/packing-suggestions")
            .cookie(session)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private Cookie login() throws Exception {
    return Sessions.login(mvc, KAKAO_IDS.incrementAndGet());
  }

  private static String body(
      String destination, String route, LocalDate start, LocalDate end, Boolean retry) {
    Map<String, Object> fields =
        new java.util.LinkedHashMap<>(
            Map.of(
                "destination",
                destination,
                "route",
                route,
                "startDate",
                start.toString(),
                "endDate",
                end.toString()));
    if (retry != null) {
      fields.put("retry", retry);
    }
    return fields.entrySet().stream()
        .map(
            e ->
                "\"%s\":%s"
                    .formatted(
                        e.getKey(),
                        e.getValue() instanceof Boolean b
                            ? b.toString()
                            : "\"" + e.getValue() + "\""))
        .collect(java.util.stream.Collectors.joining(",", "{", "}"));
  }
}
