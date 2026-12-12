package com.naneozim.carriage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.IntegrationTest;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 목록 확정과 취소 (api.md 수하물·확정·반입 검사, S19). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class ConfirmationApiTest {

  // 이 작업의 카카오 ID 범위(1_400_000_000~) 중 이 클래스 몫
  private static final AtomicLong KAKAO = new AtomicLong(1_400_200_000L);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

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
    confirm().andExpect(status().isOk());
  }

  @Test
  void 허용량을_정하지_않으면_확정할_수_없다() throws Exception {
    confirm()
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CONFIRMATION_BLOCKED"))
        .andExpect(jsonPath("$.message").value("확정하기 전에 고칠 짐이 있어요."))
        .andExpect(jsonPath("$.latest[0].type").value("BAGGAGE_MISSING"))
        .andExpect(jsonPath("$.latest[0].itemId").isEmpty());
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
    item("보조배터리", 1, 200, "CHECKED");

    confirm().andExpect(status().isOk());
  }

  @Test
  void 이미_확정이면_같은_시각이고_취소하면_풀린다() throws Exception {
    baggage("{\"noFlight\":true}");
    String first = JsonPath.read(body(confirm().andExpect(status().isOk())), "$.confirmedAt");
    confirm().andExpect(status().isOk()).andExpect(jsonPath("$.confirmedAt").value(first));

    mvc.perform(delete("/trips/{t}/me/confirmation", trip).cookie(haram).with(csrf()))
        .andExpect(status().isNoContent());
    myItems().andExpect(jsonPath("$.confirmedAt").isEmpty());
  }

  @Test
  void 멤버가_아니면_404_로그인이_없으면_401이다() throws Exception {
    long other = new TripFixtures(jdbc).trip();
    mvc.perform(post("/trips/{t}/me/confirmation", other).cookie(haram).with(csrf()))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
    mvc.perform(delete("/trips/{t}/me/confirmation", other).cookie(haram).with(csrf()))
        .andExpect(status().isNotFound());
    mvc.perform(post("/trips/{t}/me/confirmation", trip).with(csrf()))
        .andExpect(status().isUnauthorized());
    mvc.perform(delete("/trips/{t}/me/confirmation", trip).with(csrf()))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void 동시에_확정하면_확정_시각은_하나다() throws Exception {
    baggage("{\"noFlight\":true}");
    List<Callable<MockHttpServletResponse>> confirms = new ArrayList<>();
    for (int i = 0; i < 5; i++) {
      confirms.add(() -> confirm().andReturn().getResponse());
    }
    // 겹치는 순서가 매번 달라지도록 취소하고 여러 번 보낸다
    for (int round = 0; round < 10; round++) {
      mvc.perform(delete("/trips/{t}/me/confirmation", trip).cookie(haram).with(csrf()))
          .andExpect(status().isNoContent());

      List<String> times = new ArrayList<>();
      for (MockHttpServletResponse response : atOnce(confirms)) {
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
    for (int round = 0; round < 10; round++) {
      baggage("{\"noFlight\":true}");

      List<MockHttpServletResponse> responses =
          atOnce(
              List.of(
                  () -> confirm().andReturn().getResponse(),
                  () ->
                      putBaggage(
                              "{\"noFlight\":false,\"cabinAllowanceG\":7000,\"checkedAllowanceG\":15000}")
                          .andReturn()
                          .getResponse()));

      // 확정이 먼저면 허용량이 바뀌어 풀리고, 허용량이 먼저면 확정이 막힌다. 어느 쪽이든 확정은 남지 않는다
      assertThat(responses.get(0).getStatus()).as("%d번째 확정", round).isIn(200, 409);
      assertThat(responses.get(1).getStatus()).isEqualTo(200);
      assertThat(
              jdbc.queryForObject(
                  "select confirmed_at is null from member where id = ?", Boolean.class, me))
          .as("%d번째", round)
          .isTrue();
    }
  }

  /** 요청들을 한꺼번에 보내고 응답을 보낸 순서대로 돌려준다. */
  private static List<MockHttpServletResponse> atOnce(
      List<Callable<MockHttpServletResponse>> requests) throws Exception {
    CountDownLatch start = new CountDownLatch(1);
    ExecutorService pool = Executors.newFixedThreadPool(requests.size());
    try {
      List<Future<MockHttpServletResponse>> results = new ArrayList<>();
      for (Callable<MockHttpServletResponse> request : requests) {
        results.add(
            pool.submit(
                () -> {
                  start.await();
                  return request.call();
                }));
      }
      start.countDown();
      List<MockHttpServletResponse> responses = new ArrayList<>();
      for (Future<MockHttpServletResponse> result : results) {
        responses.add(result.get(20, TimeUnit.SECONDS));
      }
      return responses;
    } finally {
      pool.shutdownNow();
    }
  }

  private ResultActions confirm() throws Exception {
    return mvc.perform(post("/trips/{t}/me/confirmation", trip).cookie(haram).with(csrf()));
  }

  private void baggage(String json) throws Exception {
    putBaggage(json).andExpect(status().isOk());
  }

  private ResultActions putBaggage(String json) throws Exception {
    return mvc.perform(
        put("/trips/{t}/me/baggage", trip)
            .cookie(haram)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(json));
  }

  private long item(String name, int quantity, Integer weightG, String location) throws Exception {
    String weight = weightG == null ? "" : ",\"weightG\":" + weightG;
    String json =
        "{\"category\":\"PERSONAL\",\"name\":\"%s\",\"quantity\":%d,\"location\":\"%s\"%s}"
            .formatted(name, quantity, location, weight);
    String response =
        body(
            mvc.perform(
                    post("/trips/{t}/items", trip)
                        .cookie(haram)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated()));
    return ((Number) JsonPath.read(response, "$.id")).longValue();
  }

  private ResultActions myItems() throws Exception {
    return mvc.perform(get("/trips/{t}/me/items", trip).cookie(haram)).andExpect(status().isOk());
  }

  private static String body(ResultActions result) throws Exception {
    return result.andReturn().getResponse().getContentAsString();
  }
}
