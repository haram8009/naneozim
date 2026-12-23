package com.naneozim.carriage;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.Concurrent;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// 확정이 풀리는 경우와 짐의 기본 위치 (api.md 짐 '확정이 풀리는 경우', S19). 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class ConfirmationReleaseApiTest {

  // 이 작업의 카카오 ID 범위(1_400_000_000~) 중 이 클래스 몫
  private static final AtomicLong KAKAO = new AtomicLong(1_400_400_000L);
  private static final String FLIGHT =
      "{\"noFlight\":false,\"cabinAllowanceG\":7000,\"checkedAllowanceG\":15000}";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  long trip;
  long haramId;
  long minjiId;
  Cookie haram;
  Cookie minji;

  @BeforeEach
  void setUp() throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    long kakaoHaram = KAKAO.incrementAndGet();
    long kakaoMinji = KAKAO.incrementAndGet();
    haramId = fixtures.member(trip, fixtures.user(kakaoHaram), "하람", null);
    minjiId = fixtures.member(trip, fixtures.user(kakaoMinji), "민지", null);
    haram = Sessions.login(mvc, kakaoHaram);
    minji = Sessions.login(mvc, kakaoMinji);
    baggage(haram, FLIGHT);
    baggage(minji, FLIGHT);
  }

  @Test
  @DisplayName("NT23 확정 뒤 수량, 무게, 위치, 이름을 바꾸면 풀리고 체크·공개는 풀리지 않는다")
  void 내_짐을_바꾸면_확정이_풀린다() throws Exception {
    long book = create(haram, "{\"category\":\"PERSONAL\",\"name\":\"책\",\"weightG\":300}");
    for (String change :
        new String[] {
          "\"quantity\":2", "\"weightG\":400", "\"location\":\"CABIN\"", "\"name\":\"소설\""
        }) {
      confirm(haram);
      patchItem(haram, book, change);
      assertThat(confirmed(haramId)).as(change).isFalse();
    }
    confirm(haram);
    call(haram, post("/trips/{t}/items/{id}/check", publicId(trip), book), "{\"checked\":true}");
    patchItem(haram, book, "\"visible\":true");
    patchItem(haram, book, "\"quantity\":2");
    assertThat(confirmed(haramId)).as("같은 값").isTrue();

    call(haram, delete("/trips/{t}/items/{id}", publicId(trip), book), null);
    assertThat(confirmed(haramId)).as("개인 짐 삭제").isFalse();
  }

  @Test
  @DisplayName("NT25 민지가 필수 짐을 추가하면 모두의 확정이 풀리고, 이름을 바꾸거나 지우면 유지된다")
  void 필수_짐_추가는_모두의_확정을_푼다() throws Exception {
    confirm(haram);
    confirm(minji);
    long towel =
        create(minji, "{\"category\":\"REQUIRED\",\"name\":\"수건\",\"location\":\"CHECKED\"}");
    assertThat(confirmed(haramId)).isFalse();
    assertThat(confirmed(minjiId)).isFalse();

    confirm(haram);
    patchItem(minji, towel, "\"name\":\"타월\"");
    call(minji, delete("/trips/{t}/items/{id}", publicId(trip), towel), null);
    assertThat(confirmed(haramId)).isTrue();
  }

  @Test
  @DisplayName("NT24 확정 뒤 위험 품목인 공용 짐을 배정받으면 확정이 풀리고 위치를 비워 막는 것에 보인다")
  void 공용_짐_배정으로_차단되면_확정이_풀린다() throws Exception {
    confirm(haram);
    long battery =
        create(
            minji,
            "{\"category\":\"SHARED\",\"name\":\"보조배터리\",\"assigneeMemberId\":%d}"
                .formatted(haramId));

    assertThat(confirmed(haramId)).isFalse();
    mvc.perform(get("/trips/{t}/me/items", publicId(trip)).cookie(haram))
        .andExpect(jsonPath("$.items[0].item.location").isEmpty())
        .andExpect(jsonPath("$.confirmBlockers[0].type").value("LOCATION_REQUIRED"))
        .andExpect(jsonPath("$.confirmBlockers[0].itemId").value(battery));
  }

  @Test
  @DisplayName("NT24 영향 없는 배정은 확정을 유지하고 새 경고는 재확인한다")
  void 공용_짐의_영향에_따라_재확인한다() throws Exception {
    confirm(haram);
    String shared = "{\"category\":\"SHARED\",\"name\":\"%s\",\"weightG\":100}";
    long book = create(minji, shared.formatted("책"));
    long other = create(minji, shared.formatted("검토할짐"));
    for (long id : new long[] {book, other}) {
      call(
          minji,
          post("/trips/{t}/items/{id}/assignee", publicId(trip), id),
          "{\"version\":%d,\"assigneeMemberId\":%d}".formatted(version(id), haramId));
      assertThat(confirmed(haramId)).isEqualTo(id == book);
    }
    confirm(haram);
    assertThat(confirmed(haramId)).isTrue();
  }

  @Test
  @DisplayName("NT24 남이 고친 공용 짐이 새로 막거나 경고하면 담당자의 확정이 풀리고, 영향이 없으면 유지된다 (#659)")
  void 남이_고친_공용_짐의_영향에_따라_담당자를_재확인한다() throws Exception {
    long battery =
        create(
            haram,
            "{\"category\":\"SHARED\",\"name\":\"보조배터리\",\"assigneeMemberId\":%d}"
                .formatted(haramId));
    patchItem(
        haram, battery, "\"location\":\"CABIN\",\"weightG\":200,\"conditions\":{\"batteryWh\":37}");
    long book =
        create(
            haram,
            "{\"category\":\"SHARED\",\"name\":\"책\",\"weightG\":2000,\"location\":\"CHECKED\",\"assigneeMemberId\":%d}"
                .formatted(haramId));

    for (String harmless :
        new String[] {"\"quantity\":2", "\"weightG\":2100", "\"needsPurchase\":true"}) {
      confirm(haram);
      patchItem(minji, book, harmless);
      assertThat(confirmed(haramId)).as(harmless).isTrue();
    }

    // 위탁에 넣을 수 없는 위치, 모르는 용량, 한도를 넘는 수량, 허용량을 넘는 무게
    String[][] harms = {
      {"\"location\":\"CHECKED\"", "\"location\":\"CABIN\""},
      {"\"conditions\":{}", "\"conditions\":{\"batteryWh\":37}"},
      {"\"quantity\":30", "\"quantity\":1"},
      {"\"weightG\":8000", "\"weightG\":200"}
    };
    for (String[] harm : harms) {
      confirm(haram);
      patchItem(minji, battery, harm[0]);
      assertThat(confirmed(haramId)).as(harm[0]).isFalse();
      patchItem(minji, battery, harm[1]);
    }

    confirm(haram);
    patchItem(minji, book, "\"name\":\"검토할짐\"");
    assertThat(confirmed(haramId)).as("이름").isFalse();
  }

  @Test
  @DisplayName("NT25 필수 짐 이름이 새로 막는 물건이 되면 확정한 멤버마다 확정이 풀린다 (#659)")
  void 필수_짐_이름의_영향에_따라_모두를_재확인한다() throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    long kakao = KAKAO.incrementAndGet();
    fixtures.member(trip, fixtures.user(kakao), "허용량 없음", null);
    Cookie undecided = Sessions.login(mvc, kakao);
    long towel =
        create(minji, "{\"category\":\"REQUIRED\",\"name\":\"수건\",\"location\":\"CHECKED\"}");
    baggage(minji, "{\"noFlight\":true}");
    confirm(haram);
    confirm(minji);

    patchItem(undecided, towel, "\"name\":\"부탄가스\"");

    assertThat(confirmed(haramId)).as("비행기를 타는 멤버").isFalse();
    assertThat(confirmed(minjiId)).as("항공편 없는 멤버").isTrue();

    // 이름은 두고 품목만 바꿔도 같다
    patchItem(undecided, towel, "\"name\":\"수건\"");
    confirm(haram);
    long gas = jdbc.queryForObject("select id from catalog_item where name = '부탄가스'", Long.class);
    patchItem(undecided, towel, "\"catalogItemId\":" + gas);
    assertThat(confirmed(haramId)).as("품목").isFalse();
  }

  @Test
  @DisplayName("NT24·NT25 확정과 남의 수정이 겹쳐도 검사하지 않은 값으로 확정이 남지 않고 교착하지 않는다 (#659)")
  void 확정과_남의_수정이_겹쳐도_막힌_확정이_남지_않는다() throws Exception {
    long battery =
        create(
            minji,
            "{\"category\":\"SHARED\",\"name\":\"보조배터리\",\"assigneeMemberId\":%d}"
                .formatted(haramId));
    long towel =
        create(minji, "{\"category\":\"REQUIRED\",\"name\":\"수건\",\"location\":\"CHECKED\"}");
    patchItem(minji, battery, "\"weightG\":200,\"conditions\":{\"batteryWh\":37}");
    for (int round = 0; round < 20; round++) {
      boolean shared = round % 2 == 0;
      patchItem(minji, battery, "\"location\":\"CABIN\"");
      patchItem(haram, towel, "\"name\":\"수건\"");
      confirm(haram);
      String warning = warningVersion(haram);
      if (round % 4 >= 2) {
        // 아직 확정하지 않았으면 겹친 확정이 옛 값으로 검사하고 새로 확정을 쓰는 순서도 나온다
        call(haram, delete("/trips/{t}/me/confirmation", publicId(trip)), null);
      }
      long target = shared ? battery : towel;
      String change =
          "{\"version\":%d,%s}"
              .formatted(
                  version(target), shared ? "\"location\":\"CHECKED\"" : "\"name\":\"부탄가스\"");
      if (!shared) {
        // 이름을 바꾸는 사람의 짐은 저장이 막히지 않아야 한다
        baggage(minji, "{\"noFlight\":true}");
      }
      List<Callable<Integer>> requests = new ArrayList<>();
      requests.add(
          () -> send(minji, patch("/trips/{t}/items/{id}", publicId(trip), target), change));
      requests.add(
          () ->
              send(
                  minji,
                  patch("/trips/{t}/items/{id}", publicId(trip), shared ? towel : battery),
                  "{\"version\":%d,\"quantity\":1}".formatted(version(shared ? towel : battery))));
      for (int i = 0; i < 3; i++) {
        requests.add(
            () ->
                send(
                    haram,
                    post("/trips/{t}/me/confirmation", publicId(trip)),
                    "{\"warningVersion\":\"%s\"}".formatted(warning)));
      }

      List<Integer> statuses = Concurrent.atOnce(requests);

      assertThat(statuses.subList(0, 2)).as("%d번째 수정", round).containsOnly(200);
      assertThat(statuses.subList(2, 5)).as("%d번째 확정", round).allMatch(s -> s == 200 || s == 409);
      assertThat(confirmed(haramId)).as("%d번째", round).isFalse();
    }
  }

  @Test
  @DisplayName("NT68 위탁 허용량이 15kg이면 기본 위치는 위탁, 0kg이면 기내. 필수 짐과 담당자 바뀜도 같다")
  void 위탁_허용량이_0이면_기본_위치는_기내다() throws Exception {
    baggage(haram, "{\"noFlight\":false,\"cabinAllowanceG\":7000,\"checkedAllowanceG\":0}");
    long book = create(haram, "{\"category\":\"PERSONAL\",\"name\":\"책\"}");
    long minjiBook = create(minji, "{\"category\":\"PERSONAL\",\"name\":\"책\"}");
    create(minji, "{\"category\":\"REQUIRED\",\"name\":\"수건\"}");
    long tent = create(minji, "{\"category\":\"SHARED\",\"name\":\"텐트\"}");
    call(
        minji,
        post("/trips/{t}/items/{id}/assignee", publicId(trip), tent),
        "{\"version\":%d,\"assigneeMemberId\":%d}".formatted(version(tent), haramId));

    assertThat(location("select location from item where id = ?", book)).isEqualTo("CABIN");
    assertThat(location("select location from item where id = ?", minjiBook)).isEqualTo("CHECKED");
    assertThat(location("select location from item where id = ?", tent)).isEqualTo("CABIN");
    assertThat(
            location(
                "select s.location from required_item_state s join item i on i.id = s.item_id"
                    + " where i.trip_id = ? and s.member_id = "
                    + haramId,
                trip))
        .isEqualTo("CABIN");
  }

  @Test
  @DisplayName("NT71 확정 뒤 '항공편 없음'으로 바꾸거나 다시 허용량을 넣으면 풀린다")
  void 항공편_없음으로_바꾸면_풀린다() throws Exception {
    confirm(haram);
    baggage(haram, "{\"noFlight\":true}");
    assertThat(confirmed(haramId)).isFalse();
    confirm(haram);
    baggage(haram, FLIGHT);
    assertThat(confirmed(haramId)).isFalse();
  }

  private int send(Cookie session, MockHttpServletRequestBuilder request, String json)
      throws Exception {
    return mvc.perform(
            request
                .cookie(session)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json))
        .andReturn()
        .getResponse()
        .getStatus();
  }

  private String warningVersion(Cookie session) throws Exception {
    return JsonPath.read(
        mvc.perform(get("/trips/{t}/me/items", publicId(trip)).cookie(session))
            .andReturn()
            .getResponse()
            .getContentAsString(),
        "$.warningVersion");
  }

  private void confirm(Cookie session) throws Exception {
    String version = warningVersion(session);
    mvc.perform(
            post("/trips/{t}/me/confirmation", publicId(trip))
                .cookie(session)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"warningVersion\":\"%s\"}".formatted(version)))
        .andExpect(status().isOk());
  }

  private void baggage(Cookie session, String json) throws Exception {
    call(session, put("/trips/{t}/me/baggage", publicId(trip)), json);
  }

  private long create(Cookie session, String json) throws Exception {
    String body =
        mvc.perform(
                post("/trips/{t}/items", publicId(trip))
                    .cookie(session)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(json))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return ((Number) JsonPath.read(body, "$.id")).longValue();
  }

  /** 성공(2xx)해야 하는 요청. */
  private void call(Cookie session, MockHttpServletRequestBuilder request, String json)
      throws Exception {
    request.cookie(session).with(csrf());
    if (json != null) {
      request.contentType(MediaType.APPLICATION_JSON).content(json);
    }
    mvc.perform(request).andExpect(status().is2xxSuccessful());
  }

  /** 지금 version으로 짐을 고친다. fields는 JSON 객체 안의 바꿀 칸. */
  private void patchItem(Cookie session, long id, String fields) throws Exception {
    call(
        session,
        patch("/trips/{t}/items/{id}", publicId(trip), id),
        "{\"version\":%d,%s}".formatted(version(id), fields));
  }

  private long version(long id) {
    return jdbc.queryForObject("select version from item where id = ?", Long.class, id);
  }

  private boolean confirmed(long memberId) {
    return jdbc.queryForObject(
        "select confirmed_at is not null from member where id = ?", Boolean.class, memberId);
  }

  private String location(String sql, long id) {
    return jdbc.queryForObject(sql, String.class, id);
  }
}
