package com.naneozim.item;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 짐 체크 (api.md 짐, S8, NT37). 공용 짐 체크의 담당 규칙은 SharedItemCheckTest. 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class ItemCheckApiTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  long trip;
  long haram;
  long minji;
  long kakaoHaram;
  long kakaoMinji;

  @BeforeEach
  void setUp() {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    kakaoHaram = 60_000 + trip * 10 + 1;
    kakaoMinji = kakaoHaram + 1;
    haram = fixtures.member(trip, fixtures.user(kakaoHaram), "하람", null);
    minji = fixtures.member(trip, fixtures.user(kakaoMinji), "민지", null);
  }

  @Test
  void 내_개인_짐을_체크하고_해제한다() throws Exception {
    long id = create(kakaoHaram, "{\"category\":\"PERSONAL\",\"name\":\"충전기\"}");

    check(kakaoHaram, id, "{\"checked\":true}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(id))
        .andExpect(jsonPath("$.checked").value(true))
        .andExpect(jsonPath("$.visible").value(false));
    check(kakaoHaram, id, "{\"checked\":false}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.checked").value(false));
  }

  @Test
  void 개인_짐을_체크해도_version은_그대로라_열어_둔_수정이_409가_되지_않는다() throws Exception {
    long id = create(kakaoHaram, "{\"category\":\"PERSONAL\",\"name\":\"충전기\"}");

    check(kakaoHaram, id, "{\"checked\":true}").andExpect(jsonPath("$.version").value(0));

    mvc.perform(
            patch("/trips/{t}/items/{id}", trip, id)
                .cookie(Sessions.login(mvc, kakaoHaram))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0,\"quantity\":2}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.checked").value(true))
        .andExpect(jsonPath("$.quantity").value(2));
  }

  @Test
  void 필수_짐은_내_값만_체크되고_version은_그대로다() throws Exception {
    long id = create(kakaoHaram, "{\"category\":\"REQUIRED\",\"name\":\"여권\"}");

    check(kakaoMinji, id, "{\"checked\":true}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.category").value("REQUIRED"))
        .andExpect(jsonPath("$.checked").value(true))
        .andExpect(jsonPath("$.version").value(0));

    assertThat(stateChecked(id, minji)).isTrue();
    assertThat(stateChecked(id, haram)).isFalse();
  }

  @Test
  @DisplayName("NT37 남의 개인 짐을 체크하면 공개 여부와 관계없이 없는 짐과 같은 404이고 바뀌지 않는다")
  void 남의_개인_짐_체크는_없는_짐과_같은_404다() throws Exception {
    long hidden = create(kakaoMinji, "{\"category\":\"PERSONAL\",\"name\":\"일기장\"}");
    long shown =
        create(kakaoMinji, "{\"category\":\"PERSONAL\",\"name\":\"카메라\",\"visible\":true}");
    String missing = body(check(kakaoHaram, Long.MAX_VALUE, "{\"checked\":true}"));

    for (long id : new long[] {hidden, shown}) {
      ResultActions result =
          check(kakaoHaram, id, "{\"checked\":true}").andExpect(status().isNotFound());
      assertThat(body(result)).isEqualTo(missing);
    }
    assertThat(missing).contains("ITEM_NOT_FOUND");
    assertThat(
            jdbc.queryForObject(
                "select count(*) from item where owner_member_id = ? and checked",
                Integer.class,
                minji))
        .isZero();
  }

  @Test
  void 다른_여행방의_짐이면_404다() throws Exception {
    long id = create(kakaoHaram, "{\"category\":\"PERSONAL\",\"name\":\"충전기\"}");
    TripFixtures fixtures = new TripFixtures(jdbc);
    long other = fixtures.trip();
    fixtures.member(other, fixtures.user(kakaoHaram), "하람", null);

    mvc.perform(
            post("/trips/{t}/items/{id}/check", other, id)
                .cookie(Sessions.login(mvc, kakaoHaram))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"checked\":true}"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("ITEM_NOT_FOUND"));
  }

  @Test
  void 멤버가_아니면_404_로그인이_없으면_401이다() throws Exception {
    long id = create(kakaoHaram, "{\"category\":\"PERSONAL\",\"name\":\"충전기\"}");
    long stranger = kakaoHaram + 5;
    new TripFixtures(jdbc).user(stranger);

    check(stranger, id, "{\"checked\":true}")
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
    mvc.perform(
            post("/trips/{t}/items/{id}/check", trip, id)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"checked\":true}"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void checked가_없거나_형식이_틀리면_400이다() throws Exception {
    long id = create(kakaoHaram, "{\"category\":\"PERSONAL\",\"name\":\"충전기\"}");

    check(kakaoHaram, id, "{}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    check(kakaoHaram, id, "{\"checked\":\"yes\"}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
  }

  // 공용 짐 체크: 담당자 본인만, version을 먼저 비교한다(미정인 짐은 SharedItemCheckTest)
  @Test
  void 공용_짐은_담당자만_체크하고_아니면_403이다() throws Exception {
    long mine =
        create(
            kakaoHaram,
            "{\"category\":\"SHARED\",\"name\":\"멀티탭\",\"assigneeMemberId\":" + haram + "}");

    check(kakaoHaram, mine, "{\"checked\":true,\"version\":0}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.checked").value(true))
        .andExpect(jsonPath("$.assigneeMemberId").value(haram));
    check(kakaoMinji, mine, "{\"checked\":false,\"version\":1}")
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"))
        .andExpect(jsonPath("$.message").value("가져가는 사람만 체크할 수 있어요."));
  }

  @Test
  void 공용_짐을_오래된_version으로_체크하면_409와_최신_짐이다() throws Exception {
    long id =
        create(
            kakaoHaram,
            "{\"category\":\"SHARED\",\"name\":\"멀티탭\",\"assigneeMemberId\":" + haram + "}");
    check(kakaoHaram, id, "{\"checked\":true,\"version\":0}").andExpect(status().isOk());

    check(kakaoHaram, id, "{\"checked\":false,\"version\":0}")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("SHARED_ITEM_ASSIGNEE_CONFLICT"))
        .andExpect(jsonPath("$.latest.checked").value(true));
    check(kakaoHaram, id, "{\"checked\":false}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
  }

  @Test
  void 개인_짐의_체크와_수정이_겹쳐도_체크가_수정에_덮이지_않는다() throws Exception {
    Cookie login = Sessions.login(mvc, kakaoHaram);
    // 겹치는 순서가 매번 달라지도록 짐을 새로 만들어 여러 번 보낸다. 수량은 차례마다 달라 어느 수정이 남았는지 가린다
    for (int round = 0; round < 10; round++) {
      long id = create(kakaoHaram, "{\"category\":\"PERSONAL\",\"name\":\"충전기\"}");
      int quantity = round + 2;

      assertThat(
              atOnce(
                  () -> statusOf(checkWith(login, id)),
                  () ->
                      statusOf(
                          updateWith(login, id, "{\"version\":0,\"quantity\":" + quantity + "}"))))
          .as("개인 짐 체크는 version을 올리지 않아 수정이 409가 되지 않는다")
          .containsExactly(200, 200);
      assertThat(jdbc.queryForMap("select checked, quantity, version from item where id = ?", id))
          .as("%d번째", round)
          .containsEntry("checked", true)
          .containsEntry("quantity", quantity)
          .containsEntry("version", 1L);
    }
  }

  @Test
  void 필수_짐의_체크와_내_값_수정이_겹쳐도_둘_다_남는다() throws Exception {
    Cookie login = Sessions.login(mvc, kakaoHaram);
    for (int round = 0; round < 10; round++) {
      long id = create(kakaoMinji, "{\"category\":\"REQUIRED\",\"name\":\"여권\"}");
      int quantity = round + 2;

      assertThat(
              atOnce(
                  () -> statusOf(checkWith(login, id)),
                  () ->
                      statusOf(
                          updateWith(login, id, "{\"version\":0,\"quantity\":" + quantity + "}"))))
          .containsExactly(200, 200);
      assertThat(
              jdbc.queryForMap(
                  "select checked, quantity from required_item_state"
                      + " where item_id = ? and member_id = ?",
                  id,
                  haram))
          .as("%d번째", round)
          .containsEntry("checked", true)
          .containsEntry("quantity", quantity);
      assertThat(jdbc.queryForObject("select version from item where id = ?", Long.class, id))
          .isZero();
    }
  }

  /** 요청들을 한꺼번에 보내고 상태 코드를 보낸 순서대로 돌려준다. */
  @SafeVarargs
  private static List<Integer> atOnce(Callable<Integer>... requests) throws Exception {
    CountDownLatch start = new CountDownLatch(1);
    ExecutorService pool = Executors.newFixedThreadPool(requests.length);
    try {
      List<Future<Integer>> results = new ArrayList<>();
      for (Callable<Integer> request : requests) {
        results.add(
            pool.submit(
                () -> {
                  start.await();
                  return request.call();
                }));
      }
      start.countDown();
      List<Integer> statuses = new ArrayList<>();
      for (Future<Integer> result : results) {
        statuses.add(result.get(20, TimeUnit.SECONDS));
      }
      return statuses;
    } finally {
      pool.shutdownNow();
    }
  }

  private static int statusOf(ResultActions result) {
    return result.andReturn().getResponse().getStatus();
  }

  private ResultActions checkWith(Cookie login, long id) throws Exception {
    return mvc.perform(
        post("/trips/{t}/items/{id}/check", trip, id)
            .cookie(login)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"checked\":true}"));
  }

  private ResultActions updateWith(Cookie login, long id, String body) throws Exception {
    return mvc.perform(
        patch("/trips/{t}/items/{id}", trip, id)
            .cookie(login)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private boolean stateChecked(long itemId, long memberId) {
    return jdbc.queryForObject(
        "select checked from required_item_state where item_id = ? and member_id = ?",
        Boolean.class,
        itemId,
        memberId);
  }

  private static String body(ResultActions result) throws Exception {
    return result.andReturn().getResponse().getContentAsString();
  }

  private long create(long kakaoUserId, String body) throws Exception {
    String json =
        mvc.perform(
                post("/trips/{t}/items", trip)
                    .cookie(Sessions.login(mvc, kakaoUserId))
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return Long.parseLong(json.replaceAll(".*\"id\":(\\d+).*", "$1"));
  }

  private ResultActions check(long kakaoUserId, long id, String body) throws Exception {
    return mvc.perform(
        post("/trips/{t}/items/{id}/check", trip, id)
            .cookie(Sessions.login(mvc, kakaoUserId))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }
}
