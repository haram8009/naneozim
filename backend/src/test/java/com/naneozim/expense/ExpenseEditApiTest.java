package com.naneozim.expense;

import static com.naneozim.expense.ExpenseCreateApiTest.body;
import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.expense.application.ExpenseQuery;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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

// 지출 수정·삭제 (api.md 경비·정산, S12, S22, NT43, NT72~NT74, NT93, NT94). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class ExpenseEditApiTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired ExpenseQuery query;

  TripFixtures fixtures;
  long trip;
  long haram;
  long minji;
  long junho;
  long kakaoHaram;
  long kakaoMinji;
  long kakaoJunho;

  @BeforeEach
  void setUp() {
    fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    kakaoHaram = 80_000 + trip * 10 + 1;
    kakaoMinji = kakaoHaram + 1;
    kakaoJunho = kakaoHaram + 2;
    haram = fixtures.member(trip, fixtures.user(kakaoHaram), "하람", null);
    minji = fixtures.member(trip, fixtures.user(kakaoMinji), "민지", null);
    junho = fixtures.member(trip, fixtures.user(kakaoJunho), "준호", null);
    // 하람이 방장
    jdbc.update("update trip set host_member_id = ? where id = ?", haram, trip);
  }

  @Test
  @DisplayName("NT72 등록자와 방장이 금액·나눌 사람을 고쳐 저장하면 version이 오르고 여행 금액에 반영된다")
  void 등록자와_방장은_고칠_수_있다() throws Exception {
    long id = create(kakaoMinji, body("저녁", 40_000, minji, haram, minji));

    update(kakaoMinji, id, "{\"version\":0,\"amountWon\":30000,\"shareMemberIds\":[" + minji + "]}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.amountWon").value(30_000))
        .andExpect(jsonPath("$.shareMemberIds.length()").value(1))
        .andExpect(jsonPath("$.title").value("저녁"))
        .andExpect(jsonPath("$.version").value(1));
    update(kakaoHaram, id, "{\"version\":1,\"title\":\" 늦은 저녁 \",\"payerMemberId\":" + haram + "}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.title").value("늦은 저녁"))
        .andExpect(jsonPath("$.payerMemberId").value(haram))
        .andExpect(jsonPath("$.registeredByMemberId").value(minji))
        .andExpect(jsonPath("$.canEdit").value(true))
        .andExpect(jsonPath("$.version").value(2));
    assertThat(query.tripAmountWon(trip)).isEqualTo(30_000L);
  }

  @Test
  @DisplayName("NT72 등록자도 방장도 아닌 멤버가 고치면 403이고 지출은 그대로다")
  void 다른_멤버의_수정은_403() throws Exception {
    long id = create(kakaoMinji, body("저녁", 40_000, minji, haram, minji));

    update(kakaoJunho, id, "{\"version\":0,\"amountWon\":1}")
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"))
        .andExpect(jsonPath("$.message").value("등록한 사람과 방장만 고치거나 지울 수 있어요."));
    assertThat(query.tripAmountWon(trip)).isEqualTo(40_000L);
  }

  @Test
  @DisplayName("NT73 오래된 version이면 409와 최신 지출이고, 권한 없는 멤버도 403보다 409를 먼저 받는다")
  void 오래된_version이면_409와_최신_지출이다() throws Exception {
    long id = create(kakaoMinji, body("저녁", 40_000, minji, haram, minji));
    update(kakaoHaram, id, "{\"version\":0,\"amountWon\":35000}").andExpect(status().isOk());

    update(kakaoMinji, id, "{\"version\":0,\"amountWon\":20000}")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("EXPENSE_VERSION_CONFLICT"))
        .andExpect(jsonPath("$.message").value("다른 사람이 먼저 수정했어요."))
        .andExpect(jsonPath("$.latest.amountWon").value(35_000))
        .andExpect(jsonPath("$.latest.canEdit").value(true))
        .andExpect(jsonPath("$.latest.version").value(1));
    update(kakaoJunho, id, "{\"version\":0,\"amountWon\":20000}")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.latest.canEdit").value(false));
  }

  @Test
  void 같은_version으로_동시에_고치면_한_건만_성공하고_나머지는_409다() throws Exception {
    long id = create(kakaoMinji, body("저녁", 40_000, minji, haram, minji));
    Cookie[] logins = {Sessions.login(mvc, kakaoHaram), Sessions.login(mvc, kakaoMinji)};
    int requests = 10;
    CountDownLatch start = new CountDownLatch(1);
    ExecutorService pool = Executors.newFixedThreadPool(requests);
    try {
      List<Future<Integer>> results = new ArrayList<>();
      for (int i = 0; i < requests; i++) {
        Cookie login = logins[i % 2];
        int amount = 1_000 + i;
        results.add(
            pool.submit(
                () -> {
                  start.await();
                  return mvc.perform(
                          patch("/trips/{t}/expenses/{id}", publicId(trip), id)
                              .cookie(login)
                              .with(csrf())
                              .contentType(MediaType.APPLICATION_JSON)
                              .content("{\"version\":0,\"amountWon\":" + amount + "}"))
                      .andReturn()
                      .getResponse()
                      .getStatus();
                }));
      }
      start.countDown();
      List<Integer> statuses = new ArrayList<>();
      for (Future<Integer> result : results) {
        statuses.add(result.get(20, TimeUnit.SECONDS));
      }

      assertThat(statuses).filteredOn(code -> code == 200).hasSize(1);
      assertThat(statuses).filteredOn(code -> code == 409).hasSize(requests - 1);
      assertThat(jdbc.queryForObject("select version from expense where id = ?", Long.class, id))
          .isEqualTo(1L);
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void 고칠_때도_입력_규칙을_지킨다() throws Exception {
    long id = create(kakaoMinji, body("저녁", 40_000, minji, haram, minji));
    long other = fixtures.trip();
    long stranger = fixtures.member(other, fixtures.user(kakaoHaram + 5), "남", null);

    expect400(id, "{\"amountWon\":1000}", "입력한 내용을 다시 확인해 주세요.");
    expect400(id, "{\"version\":0,\"amountWon\":0}", "금액은 1원부터 1억 원까지 넣을 수 있어요.");
    expect400(id, "{\"version\":0,\"title\":\" \"}", "입력한 내용을 다시 확인해 주세요.");
    expect400(id, "{\"version\":0,\"shareMemberIds\":[]}", "입력한 내용을 다시 확인해 주세요.");
    expect400(id, "{\"version\":0,\"payerMemberId\":" + stranger + "}", "입력한 내용을 다시 확인해 주세요.");
  }

  @Test
  @DisplayName("NT74 나중에 참여한 멤버는 지출을 고쳐 나눌 사람에 넣을 수 있다")
  void 나중에_참여한_멤버를_고쳐서_넣는다() throws Exception {
    long id = create(kakaoHaram, body("숙소", 90_000, haram, haram, minji));
    long seoyeon = fixtures.member(trip, fixtures.user(kakaoHaram + 3), "서연", null);

    update(
            kakaoHaram,
            id,
            "{\"version\":0,\"shareMemberIds\":[" + haram + "," + minji + "," + seoyeon + "]}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.shareMemberIds.length()").value(3));
  }

  @Test
  @DisplayName("NT93 나간 멤버가 든 지출의 나눌 사람을 바꾸면 나간 멤버의 몫이 남는다")
  void 원래_있던_나간_멤버는_나눌_사람과_결제자로_남는다() throws Exception {
    long id = create(kakaoHaram, body("숙소", 90_000, junho, haram, minji, junho));
    leave(junho);
    long seoyeon = fixtures.member(trip, fixtures.user(kakaoHaram + 3), "서연", null);

    update(
            kakaoHaram,
            id,
            "{\"version\":0,\"payerMemberId\":"
                + junho
                + ",\"shareMemberIds\":["
                + haram
                + ","
                + minji
                + ","
                + junho
                + ","
                + seoyeon
                + "]}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.payerMemberId").value(junho))
        .andExpect(jsonPath("$.shareMemberIds.length()").value(4));

    // 준호가 9만 원을 냈고 4명이 22,500원씩 나눈다
    mvc.perform(get("/trips/{t}/expenses", publicId(trip)).cookie(Sessions.login(mvc, kakaoHaram)))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$.settlement.members[?(@.memberId == " + junho + ")].balanceWon")
                .value(contains(67_500)))
        .andExpect(
            jsonPath("$.settlement.members[?(@.memberId == " + seoyeon + ")].balanceWon")
                .value(contains(-22_500)));
  }

  @Test
  @DisplayName("NT94 다른 사람이 먼저 나간 멤버를 뺐으면 예전 version으로 남겨 보낸 쪽은 409다")
  void 나간_멤버를_다른_사람이_먼저_뺐으면_오래된_version은_409다() throws Exception {
    long id = create(kakaoHaram, body("숙소", 90_000, haram, haram, minji, junho));
    leave(junho);
    long seoyeon = fixtures.member(trip, fixtures.user(kakaoHaram + 3), "서연", null);
    update(kakaoHaram, id, "{\"version\":0,\"shareMemberIds\":[" + haram + "," + minji + "]}")
        .andExpect(status().isOk());

    update(
            kakaoHaram,
            id,
            "{\"version\":0,\"shareMemberIds\":["
                + haram
                + ","
                + minji
                + ","
                + junho
                + ","
                + seoyeon
                + "]}")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("EXPENSE_VERSION_CONFLICT"))
        .andExpect(jsonPath("$.latest.shareMemberIds.length()").value(2));
  }

  @Test
  void 나간_멤버_빼기와_남기기를_동시에_보내면_한_쪽은_409이고_400은_없다() throws Exception {
    int rounds = 10;
    List<Long> ids = new ArrayList<>();
    for (int i = 0; i < rounds; i++) {
      ids.add(create(kakaoMinji, body("숙소", 90_000, minji, haram, minji, junho)));
    }
    leave(junho);
    long seoyeon = fixtures.member(trip, fixtures.user(kakaoHaram + 3), "서연", null);
    Cookie host = Sessions.login(mvc, kakaoHaram);
    Cookie registrar = Sessions.login(mvc, kakaoMinji);
    String drop = "{\"version\":0,\"shareMemberIds\":[" + haram + "," + minji + "]}";
    String keep =
        "{\"version\":0,\"shareMemberIds\":["
            + haram
            + ","
            + minji
            + ","
            + junho
            + ","
            + seoyeon
            + "]}";
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      for (long id : ids) {
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> results =
            List.of(
                pool.submit(() -> patchAfter(start, registrar, id, drop)),
                pool.submit(() -> patchAfter(start, host, id, keep)));
        start.countDown();
        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> result : results) {
          statuses.add(result.get(20, TimeUnit.SECONDS));
        }

        assertThat(statuses).containsExactlyInAnyOrder(200, 409);
      }
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  @DisplayName("NT94 지출을 고칠 때 나간 멤버를 새로 넣거나 결제자로 바꾸면 400이다")
  void 나간_멤버를_새로_넣으면_400() throws Exception {
    long id = create(kakaoMinji, body("저녁", 40_000, minji, haram, minji));
    long paidByJunho = create(kakaoMinji, body("택시", 12_000, junho, haram, minji));
    leave(junho);

    // 원래 결제자였어도 나눌 사람이 아니었으면 새로 넣는 것이다
    expect400(
        paidByJunho,
        "{\"version\":0,\"shareMemberIds\":[" + haram + "," + minji + "," + junho + "]}",
        "입력한 내용을 다시 확인해 주세요.");
    expect400(
        id,
        "{\"version\":0,\"shareMemberIds\":[" + haram + "," + minji + "," + junho + "]}",
        "입력한 내용을 다시 확인해 주세요.");
    expect400(id, "{\"version\":0,\"payerMemberId\":" + junho + "}", "입력한 내용을 다시 확인해 주세요.");
  }

  @Test
  @DisplayName("NT43 등록자와 방장은 지우고 여행 금액에서 빠지며, 다른 멤버는 403이다")
  void 지출_삭제() throws Exception {
    long byMinji = create(kakaoMinji, body("저녁", 40_000, minji, haram, minji));
    long byMinji2 = create(kakaoMinji, body("택시", 12_000, minji, minji));
    long byJunho = create(kakaoJunho, body("간식", 5_000, junho, junho));

    remove(kakaoJunho, byMinji)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.message").value("등록한 사람과 방장만 고치거나 지울 수 있어요."));
    remove(kakaoMinji, byMinji).andExpect(status().isNoContent());
    remove(kakaoHaram, byMinji2).andExpect(status().isNoContent());

    assertThat(query.tripAmountWon(trip)).isEqualTo(5_000L);
    assertThat(
            jdbc.queryForObject(
                "select count(*) from expense_share where expense_id in (?, ?)",
                Long.class,
                byMinji,
                byMinji2))
        .isZero();
    assertThat(
            jdbc.queryForObject(
                "select count(*) from expense_share where expense_id = ?", Long.class, byJunho))
        .isEqualTo(1L);
    remove(kakaoMinji, byMinji)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("EXPENSE_NOT_FOUND"));
  }

  @Test
  void 다른_방의_지출은_없는_지출과_같고_비멤버는_방이_없는_것과_같다() throws Exception {
    long id = create(kakaoMinji, body("저녁", 40_000, minji, haram, minji));
    long other = fixtures.trip();
    long kakaoOther = kakaoHaram + 4;
    fixtures.member(other, fixtures.user(kakaoOther), "남", null);

    mvc.perform(
            patch("/trips/{t}/expenses/{id}", publicId(other), id)
                .cookie(Sessions.login(mvc, kakaoOther))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0,\"amountWon\":1}"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("EXPENSE_NOT_FOUND"));
    remove(kakaoOther, id)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
    mvc.perform(delete("/trips/{t}/expenses/{id}", publicId(trip), id).with(csrf()))
        .andExpect(status().isUnauthorized());
    mvc.perform(
            patch("/trips/{t}/expenses/{id}", publicId(trip), id)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0,\"amountWon\":1}"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  private long create(long kakaoUserId, String body) throws Exception {
    String json =
        mvc.perform(
                post("/trips/{t}/expenses", publicId(trip))
                    .cookie(Sessions.login(mvc, kakaoUserId))
                    .with(csrf())
                    .header("Idempotency-Key", UUID.randomUUID().toString())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return ((Number) JsonPath.read(json, "$.id")).longValue();
  }

  private ResultActions update(long kakaoUserId, long id, String body) throws Exception {
    return mvc.perform(
        patch("/trips/{t}/expenses/{id}", publicId(trip), id)
            .cookie(Sessions.login(mvc, kakaoUserId))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private ResultActions remove(long kakaoUserId, long id) throws Exception {
    return mvc.perform(
        delete("/trips/{t}/expenses/{id}", publicId(trip), id)
            .cookie(Sessions.login(mvc, kakaoUserId))
            .with(csrf()));
  }

  private int patchAfter(CountDownLatch start, Cookie login, long id, String body)
      throws Exception {
    start.await();
    return mvc.perform(
            patch("/trips/{t}/expenses/{id}", publicId(trip), id)
                .cookie(login)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andReturn()
        .getResponse()
        .getStatus();
  }

  private void leave(long member) {
    jdbc.update("update member set left_at = now() where id = ?", member);
  }

  private void expect400(long id, String body, String message) throws Exception {
    update(kakaoMinji, id, body)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.message").value(message));
  }
}
