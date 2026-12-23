package com.naneozim.carriage;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.Concurrent;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.OpenApiContract;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

// 목록 확정과 취소 (api.md 수하물·확정·반입 검사, S19). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class ConfirmationApiTest {

  // 이 작업의 카카오 ID 범위(1_400_000_000~) 중 이 클래스 몫
  private static final AtomicLong KAKAO = new AtomicLong(1_400_200_000L);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TransactionTemplate tx;

  long trip;
  long me;
  Cookie haram;

  @BeforeEach
  void setUp() throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    long kakao = KAKAO.incrementAndGet();
    me = fixtures.member(trip, fixtures.user(kakao), "하람", null);
    haram = Sessions.login(mvc, kakao);
  }

  @Autowired com.naneozim.carriage.application.RuleRefresh refresh;

  @Test
  @org.springframework.transaction.annotation.Transactional
  void 규칙이_달라지면_공유_화면의_확정도_풀린다() throws Exception {
    baggage("{\"noFlight\":false,\"cabinAllowanceG\":7000,\"checkedAllowanceG\":15000}");
    long cigarette = item("전자담배", 1, 200, "CABIN");
    approve().andExpect(status().isOk());
    refresh.refresh();
    String sql = "select confirmed_at is not null from member where id=?";
    assertThat(jdbc.queryForObject(sql, Boolean.class, me)).isTrue();
    jdbc.update(
        "update carriage_rule set note='변경된 안내' where location='CABIN' and catalog_item_id=(select catalog_item_id from item where id=?)",
        cigarette);
    refresh.refresh();
    assertThat(jdbc.queryForObject(sql, Boolean.class, me)).isFalse();
  }

  @Test
  void 미탑승자는_기내_짐의_무게를_생략한다() throws Exception {
    baggage("{\"noFlight\":true}");
    item("개인 짐", 1, null, "CABIN");
    confirm().andExpect(status().isOk());
  }

  @Test
  @DisplayName("NT21 기내·위탁 짐에 무게가 없으면 확정할 수 없고, 몸에 지닌 짐이면 확정된다")
  void 무게_없는_짐은_확정을_막는다() throws Exception {
    baggage("{\"noFlight\":false,\"cabinAllowanceG\":7000,\"checkedAllowanceG\":15000}");
    long mat = item("요가매트", 1, null, "CHECKED");

    confirm()
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CONFIRMATION_BLOCKED"))
        .andExpect(jsonPath("$.latest.length()").value(1))
        .andExpect(jsonPath("$.latest[0].type").value("WEIGHT_MISSING"))
        .andExpect(jsonPath("$.latest[0].itemId").value(mat));
    jdbc.update("update item set location = 'ON_BODY' where id = ?", mat);
    approve().andExpect(status().isOk());
  }

  @Test
  void 허용량을_정하지_않으면_확정할_수_없다() throws Exception {
    confirm()
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CONFIRMATION_BLOCKED"))
        .andExpect(jsonPath("$.message").value("확정하기 전에 고칠 짐이 있어요."))
        .andExpect(jsonPath("$.latest[0].type").value("BAGGAGE_MISSING"))
        .andExpect(jsonPath("$.latest[0].itemId").isEmpty())
        .andExpect(
            content()
                .json(
                    OpenApiContract.example(
                        "POST", "/trips/{tripId}/me/confirmation", 409, "baggageMissing"),
                    JsonCompareMode.STRICT));
  }

  @Test
  @DisplayName("NT27·NT70 위험 품목의 위치를 고르지 않으면 허용량을 정한 멤버는 막히고, 항공편 없음이면 확정된다")
  void 위험_품목의_위치를_고르지_않으면_확정을_막는다() throws Exception {
    baggage("{\"noFlight\":false,\"cabinAllowanceG\":7000,\"checkedAllowanceG\":15000}");
    long battery = item("보조배터리", 1, 200, "CABIN");
    jdbc.update("update item set location = null where id = ?", battery);

    confirm()
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.latest[0].type").value("LOCATION_REQUIRED"))
        .andExpect(jsonPath("$.latest[0].itemId").value(battery));
    baggage("{\"noFlight\":true}");
    confirm().andExpect(status().isOk());
  }

  @Test
  @DisplayName("NT22 반입 경고가 있어도 확인 뒤 확정된다")
  void 경고가_있어도_확정된다() throws Exception {
    baggage("{\"noFlight\":false,\"cabinAllowanceG\":7000,\"checkedAllowanceG\":15000}");
    item("확인할물건", 1, 200, "CHECKED");
    confirm()
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.latest[0].type").value("CARRIAGE_NEEDS_REVIEW"));
    String old = JsonPath.read(body(myItems()), "$.warningVersion");
    item("다른물건", 1, 200, "CHECKED");
    approve(old).andExpect(status().isConflict());
    approve().andExpect(status().isOk());
    myItems()
        .andExpect(jsonPath("$.confirmWarnings.length()").value(2))
        .andExpect(jsonPath("$.confirmedAt").isNotEmpty());
  }

  @Test
  void 버전이_빠진_확인_객체는_거절한다() throws Exception {
    mvc.perform(
            post("/trips/{t}/me/confirmation", publicId(trip))
                .cookie(haram)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void 금지와_조건_누락은_확인해도_막는다() throws Exception {
    baggage("{\"noFlight\":false,\"cabinAllowanceG\":7000,\"checkedAllowanceG\":15000}");
    item("보조배터리", 1, 200, "CHECKED");
    item("샴푸", 1, 300, "CABIN");
    approve()
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.latest[0].type").value("CARRIAGE_FORBIDDEN"))
        .andExpect(jsonPath("$.latest[1].type").value("CARRIAGE_LIMITED"));
  }

  private ResultActions approve() throws Exception {
    return approve(JsonPath.read(body(myItems()), "$.warningVersion"));
  }

  private ResultActions approve(String version) throws Exception {
    return mvc.perform(
        post("/trips/{t}/me/confirmation", publicId(trip))
            .cookie(haram)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"warningVersion\":\"%s\"}".formatted(version)));
  }

  @Test
  void 이미_확정이면_같은_시각이고_취소하면_풀린다() throws Exception {
    baggage("{\"noFlight\":true}");
    String first = JsonPath.read(body(confirm().andExpect(status().isOk())), "$.confirmedAt");
    confirm().andExpect(status().isOk()).andExpect(jsonPath("$.confirmedAt").value(first));

    mvc.perform(delete("/trips/{t}/me/confirmation", publicId(trip)).cookie(haram).with(csrf()))
        .andExpect(status().isNoContent());
    myItems().andExpect(jsonPath("$.confirmedAt").isEmpty());
  }

  @Test
  void 멤버가_아니면_404_로그인이_없으면_401이다() throws Exception {
    long other = new TripFixtures(jdbc).trip();
    mvc.perform(post("/trips/{t}/me/confirmation", publicId(other)).cookie(haram).with(csrf()))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
    mvc.perform(delete("/trips/{t}/me/confirmation", publicId(other)).cookie(haram).with(csrf()))
        .andExpect(status().isNotFound());
    mvc.perform(post("/trips/{t}/me/confirmation", publicId(trip)).with(csrf()))
        .andExpect(status().isUnauthorized());
    mvc.perform(delete("/trips/{t}/me/confirmation", publicId(trip)).with(csrf()))
        .andExpect(status().isUnauthorized());
  }

  @Test
  @DisplayName("같은 멤버가 동시에 확정해도 확정 시각은 하나다")
  void 동시에_확정하면_확정_시각은_하나다() throws Exception {
    baggage("{\"noFlight\":true}");
    List<Callable<MockHttpServletResponse>> confirms = new ArrayList<>();
    for (int i = 0; i < 5; i++) {
      confirms.add(() -> confirm().andReturn().getResponse());
    }
    // 겹치는 순서가 매번 달라지도록 취소하고 여러 번 보낸다
    for (int round = 0; round < 10; round++) {
      mvc.perform(delete("/trips/{t}/me/confirmation", publicId(trip)).cookie(haram).with(csrf()))
          .andExpect(status().isNoContent());

      List<String> times = new ArrayList<>();
      for (MockHttpServletResponse response : Concurrent.atOnce(confirms)) {
        assertThat(response.getStatus()).isEqualTo(200);
        times.add(JsonPath.read(response.getContentAsString(), "$.confirmedAt"));
      }
      String saved = JsonPath.read(body(myItems()), "$.confirmedAt");
      assertThat(times).as("%d번째", round).containsOnly(saved);
    }
  }

  @Test
  @DisplayName("NT23 확정과 허용량 저장이 겹쳐도 검사하지 않은 허용량으로 확정이 남지 않는다")
  void 확정과_허용량_저장이_겹쳐도_검사하지_않은_허용량으로_확정이_남지_않는다() throws Exception {
    // 항공편 없음이면 확정되고, 허용량을 넣으면 위치를 고르지 않은 보조배터리가 확정을 막는다
    long battery = item("보조배터리", 1, 200, "CABIN");
    jdbc.update("update item set location = null where id = ?", battery);
    // 허용량 저장 하나에 확정 여럿을 겹쳐, 확정이 저장 도중에 옛 허용량을 읽는 순서가 매 라운드 나올 수 있게 한다
    List<Callable<MockHttpServletResponse>> requests = new ArrayList<>();
    requests.add(
        () ->
            putBaggage("{\"noFlight\":false,\"cabinAllowanceG\":7000,\"checkedAllowanceG\":15000}")
                .andReturn()
                .getResponse());
    for (int i = 0; i < 4; i++) {
      requests.add(() -> confirm().andReturn().getResponse());
    }
    for (int round = 0; round < 20; round++) {
      baggage("{\"noFlight\":true}");

      List<MockHttpServletResponse> responses = Concurrent.atOnce(requests);

      // 확정이 먼저면 허용량이 바뀌어 풀리고, 허용량이 먼저면 확정이 막힌다. 어느 쪽이든 확정은 남지 않는다
      assertThat(responses.get(0).getStatus()).isEqualTo(200);
      assertThat(responses.subList(1, responses.size()))
          .extracting(MockHttpServletResponse::getStatus)
          .as("%d번째 확정", round)
          .allMatch(code -> code == 200 || code == 409);
      assertThat(
              jdbc.queryForObject(
                  "select confirmed_at is null from member where id = ?", Boolean.class, me))
          .as("%d번째", round)
          .isTrue();
    }
  }

  @Test
  @DisplayName("NT23 허용량 저장이 멤버 행을 잡고 있는 동안 온 확정은 저장이 끝난 뒤의 허용량으로 검사한다")
  void 허용량_저장_중에_온_확정은_바뀐_허용량으로_검사한다() throws Exception {
    long battery = item("보조배터리", 1, 200, "CABIN");
    jdbc.update("update item set location = null where id = ?", battery);
    baggage("{\"noFlight\":true}");
    CountDownLatch locked = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      // 허용량 저장(BaggageService)과 같은 순서: 멤버 행을 잠그고, 허용량을 넣고, 확정을 풀었지만 아직 커밋하지 않았다
      Future<?> saving =
          pool.submit(
              () ->
                  tx.executeWithoutResult(
                      s -> {
                        jdbc.queryForObject(
                            "select id from member where id = ? for update", Long.class, me);
                        jdbc.update(
                            "update member_baggage set no_flight = false, cabin_allowance_g = 7000,"
                                + " checked_allowance_g = 15000 where member_id = ?",
                            me);
                        jdbc.update("update member set confirmed_at = null where id = ?", me);
                        locked.countDown();
                        await(release);
                      }));
      locked.await();
      Future<MockHttpServletResponse> confirming =
          pool.submit(() -> confirm().andReturn().getResponse());

      Thread.sleep(500);
      assertThat(confirming.isDone()).as("허용량 저장이 끝나기 전에는 확정하지 않는다").isFalse();
      release.countDown();
      saving.get(10, TimeUnit.SECONDS);
      MockHttpServletResponse response = confirming.get(10, TimeUnit.SECONDS);
      assertThat(response.getStatus()).isEqualTo(409);
      assertThat((String) JsonPath.read(response.getContentAsString(), "$.latest[0].type"))
          .isEqualTo("LOCATION_REQUIRED");
      assertThat(
              jdbc.queryForObject(
                  "select confirmed_at is null from member where id = ?", Boolean.class, me))
          .isTrue();
    } finally {
      release.countDown();
      pool.shutdownNow();
    }
  }

  private static void await(CountDownLatch latch) {
    try {
      latch.await();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  @Test
  @DisplayName("NT23 허용량 저장이 겹쳐도 늦은 저장은 앞 저장 뒤의 값과 비교해 그 사이의 확정을 푼다")
  void 겹친_허용량_저장은_앞_저장_뒤의_확정을_푼다() throws Exception {
    baggage("{\"noFlight\":true}");
    CountDownLatch locked = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      // 앞 저장이 멤버 행을 잡고 허용량을 넣었고, 그 값으로 확정까지 됐지만 아직 커밋하지 않았다
      Future<?> earlier =
          pool.submit(
              () ->
                  tx.executeWithoutResult(
                      s -> {
                        jdbc.queryForObject(
                            "select id from member where id = ? for update", Long.class, me);
                        jdbc.update(
                            "update member_baggage set no_flight = false, cabin_allowance_g = 7000,"
                                + " checked_allowance_g = 15000 where member_id = ?",
                            me);
                        jdbc.update("update member set confirmed_at = now() where id = ?", me);
                        locked.countDown();
                        await(release);
                      }));
      locked.await();
      // 늦은 저장은 처음 값(항공편 없음)으로 되돌린다. 앞 저장을 못 보고 비교하면 바뀐 것이 없다고 보고 확정을 남긴다
      Future<Integer> later =
          pool.submit(
              () -> putBaggage("{\"noFlight\":true}").andReturn().getResponse().getStatus());

      Thread.sleep(500);
      assertThat(later.isDone()).as("앞 저장이 끝나기 전에는 이전 값을 읽지 않는다").isFalse();
      release.countDown();
      earlier.get(10, TimeUnit.SECONDS);
      assertThat(later.get(10, TimeUnit.SECONDS)).isEqualTo(200);
      assertThat(
              jdbc.queryForObject(
                  "select confirmed_at is null from member where id = ?", Boolean.class, me))
          .as("허용량이 확정 때와 달라졌으니 확정이 풀린다")
          .isTrue();
    } finally {
      release.countDown();
      pool.shutdownNow();
    }
  }

  private ResultActions confirm() throws Exception {
    return mvc.perform(
        post("/trips/{t}/me/confirmation", publicId(trip)).cookie(haram).with(csrf()));
  }

  private void baggage(String json) throws Exception {
    putBaggage(json).andExpect(status().isOk());
  }

  private ResultActions putBaggage(String json) throws Exception {
    return mvc.perform(
        put("/trips/{t}/me/baggage", publicId(trip))
            .cookie(haram)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(json));
  }

  private long item(String name, int quantity, Integer weightG, String location) throws Exception {
    String weight = weightG == null ? "" : ",\"weightG\":" + weightG;
    // 용량을 모르는 보조배터리는 확정을 막는다(S25)
    String conditions = name.equals("보조배터리") ? ",\"conditions\":{\"batteryWh\":37}" : "";
    String json =
        "{\"category\":\"PERSONAL\",\"name\":\"%s\",\"quantity\":%d,\"location\":\"%s\"%s%s}"
            .formatted(name, quantity, location, weight, conditions);
    String response =
        body(
            mvc.perform(
                    post("/trips/{t}/items", publicId(trip))
                        .cookie(haram)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated()));
    return ((Number) JsonPath.read(response, "$.id")).longValue();
  }

  private ResultActions myItems() throws Exception {
    return mvc.perform(get("/trips/{t}/me/items", publicId(trip)).cookie(haram))
        .andExpect(status().isOk());
  }

  private static String body(ResultActions result) throws Exception {
    return result.andReturn().getResponse().getContentAsString();
  }
}
