package com.naneozim.onboarding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.recommendation.infra.ModelFailure;
import com.naneozim.support.FakeResponsesClient;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 방 만들기의 처음 짐 고르기(api.md 처음 짐 고르기 POST /trips 덧붙임, S5, NT98·NT104, 작업표 T10).
// 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class CreateTripInitialItemsApiTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(1_000_104_000);
  private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Seoul"));

  /** 다음 해 6월: 오늘이 언제든 지난 날짜가 아니고 출발 월은 6이다. */
  private static final LocalDate JUNE = LocalDate.of(TODAY.getYear() + 1, 6, 10);

  /** 미리 만든 여행지가 아닌 이름(가상섬)에 줄 AI 답. */
  private static final String ISLAND_TAGS =
      "{\"known\":true,\"destinationTags\":[],\"monthTags\":[\"HOT\",\"RAINY\",\"STRONG_SUN\",\"MOSQUITO\",\"WATER\"]}";

  private static final String NOT_CHOOSABLE = "고를 수 없는 짐이 있어요. 다시 불러와 주세요.";
  private static final String CHECK_INPUT = "입력한 내용을 다시 확인해 주세요.";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired FakeResponsesClient fake;

  @BeforeEach
  void setUp() {
    fake.reset();
    jdbc.update(
        "delete from destination_profile where source = 'GENERATED'"
            + " and destination_key in ('오키나와', '가상섬', '모르는섬', '꺼진섬', '실패섬')");
  }

  @Test
  @DisplayName("NT98 오키나와에서 기본 공용·필수 짐과 모기 기피제만 체크하면 그 짐들만 생기고 방장의 개인 짐은 고를 차례로 남는다")
  void 체크한_공용_필수_짐만_만들고_방장의_개인_짐은_만들지_않는다() throws Exception {
    // 오키나와는 미리 만든 여행지(V14)라 저장된 태그를 쓴다
    Cookie session = login();
    List<Map<String, Object>> suggested = suggest(session, "오키나와", JUNE, JUNE.plusDays(3), "READY");
    List<Long> chosen = new ArrayList<>();
    for (Map<String, Object> line : suggested) {
      if (!(Boolean) line.get("recommended") || "모기 기피제".equals(line.get("name"))) {
        chosen.add(((Number) line.get("catalogItemId")).longValue());
      }
    }

    long tripId = created(session, body("오키나와", JUNE, JUNE.plusDays(3), chosen));

    assertThat(names(tripId, "SHARED"))
        .containsExactly("상비약", "멀티탭", "물티슈", "지퍼백", "멀티 어댑터", "모기 기피제")
        .doesNotContain("돗자리");
    assertThat(names(tripId, "REQUIRED")).containsExactly("여권", "휴대폰 충전기", "지갑");
    assertThat(names(tripId, "PERSONAL")).as("방장도 방을 만든 뒤 개인 짐을 고른다").isEmpty();
    // 공용 짐 수량은 제안과 같다
    Map<String, Integer> suggestedQuantity =
        suggested.stream()
            .filter(line -> "SHARED".equals(line.get("category")))
            .collect(
                Collectors.toMap(
                    line -> (String) line.get("name"), line -> (Integer) line.get("quantity")));
    for (Map<String, Object> row :
        jdbc.queryForList(
            "select name, quantity from item where trip_id = ? and category = 'SHARED'", tripId)) {
      assertThat(row.get("quantity")).isEqualTo(suggestedQuantity.get((String) row.get("name")));
    }
    Map<String, Object> host = host(tripId);
    assertThat(host.get("initial_items_chosen_at")).as("고를 차례").isNull();
    assertThat(
            jdbc.queryForObject(
                "select count(*) from required_item_state where member_id = ?",
                Integer.class,
                host.get("id")))
        .as("방장에게도 필수 짐 값 행")
        .isEqualTo(3);
    assertThat(recommendation(tripId))
        .containsEntry("status", "READY")
        .containsEntry(
            "tags",
            jdbc.queryForObject(
                "select tags::text from destination_profile where destination_key = '오키나와'"
                    + " and route = 'INTERNATIONAL' and start_month = 6 and source = 'SEEDED'"
                    // 태그 버전을 올리면 버전마다 SEEDED 행이 있다(V14·V15). 지금 읽는 것은 가장 높은 버전이다
                    + " and tag_version = (select max(tag_version) from destination_profile)",
                String.class));
    assertThat(fake.calls()).as("미리 만든 여행지는 제안도 방 만들기도 AI를 부르지 않는다").isEmpty();
  }

  @Test
  @DisplayName("NT104 제안에 없던 품목을 넣으면 거부하고 아무것도 만들지 않는다")
  void 제안에_없던_품목은_거부한다() throws Exception {
    fake.respondWith(ISLAND_TAGS);
    Cookie session = login();
    suggest(session, "가상섬", JUNE, JUNE.plusDays(3), "READY");

    // 다른 노선의 제안에만 있는 품목(국내에는 멀티 어댑터가 없다)
    rejected(
        bodyWithRoute("가상섬", "DOMESTIC", JUNE, JUNE.plusDays(3), List.of(catalogId("멀티 어댑터"))),
        NOT_CHOOSABLE);
    // 사전에 없는 품목
    rejected(body("가상섬", JUNE, JUNE.plusDays(3), List.of(999_999_999L)), NOT_CHOOSABLE);
    // 다른 출발 월이면 저장된 결과가 없어 기본 짐만 고를 수 있다
    rejected(
        body("가상섬", JUNE.plusMonths(1), JUNE.plusMonths(1), List.of(catalogId("모기 기피제"))),
        NOT_CHOOSABLE);
    assertThat(fake.calls()).hasSize(1);
  }

  @Test
  void 개인_짐_품목을_보내면_거부한다() throws Exception {
    fake.respondWith(ISLAND_TAGS);
    Cookie session = login();
    suggest(session, "가상섬", JUNE, JUNE.plusDays(3), "READY");

    // 기본 개인 짐(속옷)과 추천 개인 짐(수영복)은 방 만들기에서 고르지 않는다
    rejected(body("가상섬", JUNE, JUNE.plusDays(3), List.of(catalogId("속옷"))), NOT_CHOOSABLE);
    rejected(body("가상섬", JUNE, JUNE.plusDays(3), List.of(catalogId("수영복"))), NOT_CHOOSABLE);
  }

  @Test
  @DisplayName("NT100 여행지를 모르면 NONE으로 남기고 추천 짐은 고를 수 없다")
  void 여행지를_모르면_NONE이다() throws Exception {
    fake.respondWith("{\"known\":false,\"destinationTags\":[],\"monthTags\":[]}");
    Cookie session = login();
    List<Long> defaults = ids(suggest(session, "모르는섬", JUNE, JUNE.plusDays(3), "NONE"));

    rejected(body("모르는섬", JUNE, JUNE.plusDays(3), List.of(catalogId("모기 기피제"))), NOT_CHOOSABLE);
    long tripId = created(session, body("모르는섬", JUNE, JUNE.plusDays(3), defaults));

    assertThat(recommendation(tripId)).containsEntry("status", "NONE").containsEntry("tags", "{}");
  }

  @Test
  @DisplayName("추천 기능을 꺼도 기본 짐 체크 목록대로 만들고 OFF로 남긴다")
  void 추천을_끄면_OFF이고_체크_목록과_같은_결과다() throws Exception {
    fake.setEnabled(false);
    Cookie session = login();
    List<Map<String, Object>> suggested = suggest(session, "꺼진섬", JUNE, JUNE.plusDays(3), "OFF");

    long tripId = created(session, body("꺼진섬", JUNE, JUNE.plusDays(3), ids(suggested)));

    assertThat(recommendation(tripId)).containsEntry("status", "OFF").containsEntry("tags", "{}");
    List<String> expected =
        suggested.stream().map(line -> line.get("category") + ":" + line.get("name")).toList();
    assertThat(
            jdbc.queryForList(
                "select category || ':' || name from item where trip_id = ?"
                    + " and category in ('SHARED', 'REQUIRED') order by category desc, id",
                String.class,
                tripId))
        .isEqualTo(expected);
    // 옛 요청(기본 목록 전부)과 공용·필수 짐이 같다
    long oldTripId = created(login(), body("꺼진섬", JUNE, JUNE.plusDays(3), null));
    assertThat(sharedAndRequired(tripId)).isEqualTo(sharedAndRequired(oldTripId));
  }

  @Test
  @DisplayName("저장된 제안이 없으면 AI를 부르지 않고 SKIPPED로 남긴다")
  void 저장된_결과가_없으면_SKIPPED이고_AI를_부르지_않는다() throws Exception {
    fake.failWith(ModelFailure.TIMEOUT);
    Cookie session = login();
    List<Long> defaults = ids(suggest(session, "실패섬", JUNE, JUNE.plusDays(3), "FAILED"));

    long tripId = created(session, body("실패섬", JUNE, JUNE.plusDays(3), defaults));

    assertThat(recommendation(tripId))
        .containsEntry("status", "SKIPPED")
        .containsEntry("tags", "{}");
    assertThat(fake.calls()).hasSize(1);
  }

  @Test
  void 빈_배열이면_공용_필수_짐_없이_방을_만든다() throws Exception {
    Cookie session = login();
    long tripId = created(session, body("실패섬", JUNE, JUNE.plusDays(3), List.of()));

    assertThat(
            jdbc.queryForObject(
                "select count(*) from item where trip_id = ?", Integer.class, tripId))
        .isZero();
    assertThat(host(tripId).get("initial_items_chosen_at")).isNull();
    assertThat(recommendation(tripId)).containsEntry("status", "SKIPPED");
  }

  @Test
  void 같은_품목을_두_번_보내거나_50개를_넘거나_목록이_없으면_거부한다() throws Exception {
    long passport = catalogId("여권");
    rejected(body("실패섬", JUNE, JUNE.plusDays(3), List.of(passport, passport)), CHECK_INPUT);
    rejected(
        body("실패섬", JUNE, JUNE.plusDays(3), LongStream.rangeClosed(1, 51).boxed().toList()),
        CHECK_INPUT);
    String noIds =
        body("실패섬", JUNE, JUNE.plusDays(3), null).replace("}\n", ",\"initialItems\":{}}\n");
    rejected(noIds, CHECK_INPUT);
    rejected(noIds.replace("{}", "{\"catalogItemIds\":[null]}"), CHECK_INPUT);
  }

  @Test
  void 처음_짐을_보내지_않으면_지금처럼_기본_목록_전부를_만들고_추천_상태를_남기지_않는다() throws Exception {
    long tripId = created(login(), body("실패섬", JUNE, JUNE.plusDays(3), null));

    assertThat(names(tripId, "PERSONAL")).isNotEmpty();
    assertThat(host(tripId).get("initial_items_chosen_at")).isNotNull();
    assertThat(
            jdbc.queryForObject(
                "select count(*) from trip_recommendation where trip_id = ?",
                Integer.class,
                tripId))
        .isZero();
  }

  @Test
  void 로그인하지_않으면_401이다() throws Exception {
    mvc.perform(
            post("/trips")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("실패섬", JUNE, JUNE.plusDays(3), List.of())))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  private Cookie login() throws Exception {
    return Sessions.login(mvc, KAKAO_IDS.incrementAndGet());
  }

  private List<Map<String, Object>> suggest(
      Cookie session, String destination, LocalDate start, LocalDate end, String status)
      throws Exception {
    String response =
        mvc.perform(
                post("/packing-suggestions")
                    .cookie(session)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {"destination":"%s","route":"INTERNATIONAL","startDate":"%s","endDate":"%s"}
                        """
                            .formatted(destination, start, end)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value(status))
            .andReturn()
            .getResponse()
            .getContentAsString();
    return JsonPath.read(response, "$.items");
  }

  private static List<Long> ids(List<Map<String, Object>> lines) {
    return lines.stream().map(line -> ((Number) line.get("catalogItemId")).longValue()).toList();
  }

  private long created(Cookie session, String json) throws Exception {
    String response =
        create(session, json)
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return TripFixtures.adopt(jdbc, JsonPath.read(response, "$.tripId"));
  }

  private ResultActions create(Cookie session, String json) throws Exception {
    return mvc.perform(
        post("/trips")
            .cookie(session)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(json));
  }

  /** 거부한 요청은 아무것도 만들지 않는다: 새 사용자로 보내고 멤버 행이 없는지 본다. */
  private void rejected(String json, String message) throws Exception {
    long kakao = KAKAO_IDS.incrementAndGet();
    create(Sessions.login(mvc, kakao), json)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.message").value(message));
    assertThat(
            jdbc.queryForObject(
                "select count(*) from member m join app_user u on u.id = m.user_id"
                    + " where u.kakao_user_id = ?",
                Integer.class,
                kakao))
        .isZero();
  }

  private long catalogId(String name) {
    return jdbc.queryForObject("select id from catalog_item where name = ?", Long.class, name);
  }

  private List<String> names(long tripId, String category) {
    return jdbc.queryForList(
        "select name from item where trip_id = ? and category = ? order by id",
        String.class,
        tripId,
        category);
  }

  private List<String> sharedAndRequired(long tripId) {
    return jdbc.queryForList(
        "select category || ':' || name || ':' || coalesce(quantity, 0) from item"
            + " where trip_id = ? and category in ('SHARED', 'REQUIRED') order by category, name",
        String.class,
        tripId);
  }

  private Map<String, Object> host(long tripId) {
    return jdbc.queryForMap(
        "select m.* from member m join trip t on t.host_member_id = m.id where t.id = ?", tripId);
  }

  private Map<String, Object> recommendation(long tripId) {
    return jdbc.queryForMap(
        "select status, tags::text as tags from trip_recommendation where trip_id = ?", tripId);
  }

  private static String body(
      String destination, LocalDate start, LocalDate end, List<Long> catalogItemIds) {
    return bodyWithRoute(destination, "INTERNATIONAL", start, end, catalogItemIds);
  }

  private static String bodyWithRoute(
      String destination, String route, LocalDate start, LocalDate end, List<Long> catalogItemIds) {
    String initial =
        catalogItemIds == null
            ? ""
            : ",\"initialItems\":{\"catalogItemIds\":%s}".formatted(catalogItemIds);
    return """
        {"destination":"%s","route":"%s","startDate":"%s","endDate":"%s","hostName":"하람"%s}
        """
        .formatted(destination, route, start, end, initial);
  }
}
