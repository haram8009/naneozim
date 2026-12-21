package com.naneozim.expense;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.expense.application.ExpenseQuery;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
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
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 지출 등록 (api.md 경비·정산, S11, NT39~NT42). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class ExpenseCreateApiTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired ExpenseQuery query;

  TripFixtures fixtures;
  long trip;
  long haram;
  long minji;
  long kakaoHaram;
  long kakaoMinji;

  @BeforeEach
  void setUp() {
    fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    kakaoHaram = 70_000 + trip * 10 + 1;
    kakaoMinji = kakaoHaram + 1;
    haram = fixtures.member(trip, fixtures.user(kakaoHaram), "하람", null);
    minji = fixtures.member(trip, fixtures.user(kakaoMinji), "민지", null);
    jdbc.update("update trip set host_member_id = ? where id = ?", haram, trip);
  }

  @Test
  @DisplayName("NT39 출발 전에 40,000원을 전원 나누기로 등록하면 여행 금액에 더해진다")
  void 지출을_등록하면_201과_지출이고_여행_금액에_더해진다() throws Exception {
    create(kakaoMinji, UUID.randomUUID(), body(" 저녁 ", 40_000, minji, haram, minji))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.title").value("저녁"))
        .andExpect(jsonPath("$.amountWon").value(40_000))
        .andExpect(jsonPath("$.payerMemberId").value(minji))
        .andExpect(jsonPath("$.shareMemberIds.length()").value(2))
        .andExpect(jsonPath("$.registeredByMemberId").value(minji))
        .andExpect(jsonPath("$.itemId").isEmpty())
        .andExpect(jsonPath("$.itemName").isEmpty())
        .andExpect(jsonPath("$.canEdit").value(true))
        .andExpect(jsonPath("$.version").value(0));

    assertThat(query.tripAmountWon(trip)).isEqualTo(40_000L);
  }

  @Test
  @DisplayName("NT40 0원, 음수, 소수, 1억 1원, 나눌 사람 0명은 거부하고 1원과 1억 원은 등록한다")
  void 금액과_나눌_사람_범위() throws Exception {
    String range = "금액은 1원부터 1억 원까지 넣을 수 있어요.";
    expect400(body("저녁", 0, haram, haram), range);
    expect400(body("저녁", -1, haram, haram), range);
    expect400(body("저녁", 100_000_001, haram, haram), range);
    expect400(
        "{\"title\":\"저녁\",\"amountWon\":1.5,\"payerMemberId\":"
            + haram
            + ",\"shareMemberIds\":["
            + haram
            + "]}",
        "입력한 내용을 다시 확인해 주세요.");
    expect400(body("저녁", 1_000, haram), "입력한 내용을 다시 확인해 주세요.");
    expect400(body("  ", 1_000, haram, haram), "입력한 내용을 다시 확인해 주세요.");
    expect400(body("가".repeat(21), 1_000, haram, haram), "입력한 내용을 다시 확인해 주세요.");
    expect400(body("🍜".repeat(21), 1_000, haram, haram), "입력한 내용을 다시 확인해 주세요.");

    create(kakaoHaram, UUID.randomUUID(), body("1원", 1, haram, haram))
        .andExpect(status().isCreated());
    create(kakaoHaram, UUID.randomUUID(), body("가".repeat(20), 100_000_000, haram, haram))
        .andExpect(status().isCreated());
    // 항목 길이는 문자(코드 포인트)로 센다: 이모지 20개는 UTF-16으로 40이지만 20자다
    create(kakaoHaram, UUID.randomUUID(), body("🍜".repeat(20), 1, haram, haram))
        .andExpect(status().isCreated());
    assertThat(query.tripAmountWon(trip)).isEqualTo(100_000_002L);
  }

  @Test
  @DisplayName("NT42 다른 방 멤버나 나간 멤버를 결제자나 나눌 사람으로 고르면 거부한다")
  void 결제자와_나눌_사람은_이_방의_나가지_않은_멤버다() throws Exception {
    long other = fixtures.trip();
    long stranger = fixtures.member(other, fixtures.user(kakaoHaram + 5), "남", null);
    long left = fixtures.member(trip, fixtures.user(kakaoHaram + 6), "나간", null, Instant.now());

    expect400(body("저녁", 1_000, stranger, haram), "입력한 내용을 다시 확인해 주세요.");
    expect400(body("저녁", 1_000, haram, haram, stranger), "입력한 내용을 다시 확인해 주세요.");
    expect400(body("저녁", 1_000, left, haram), "입력한 내용을 다시 확인해 주세요.");
    expect400(body("저녁", 1_000, haram, left), "입력한 내용을 다시 확인해 주세요.");
    assertThat(query.tripAmountWon(trip)).isZero();
  }

  @Test
  void 구매_지출에_itemVersion이_없거나_멱등키가_없으면_400이다() throws Exception {
    long item =
        jdbc.queryForObject(
            """
            insert into item (trip_id, category, name, quantity, weight_estimated, checked,
                              needs_purchase, version, created_at, updated_at)
            values (?, 'SHARED', '멀티탭', 1, false, false, false, 0, now(), now()) returning id
            """,
            Long.class,
            trip);
    String purchase =
        "{\"title\":\"멀티탭\",\"amountWon\":1000,\"payerMemberId\":"
            + haram
            + ",\"shareMemberIds\":["
            + haram
            + "],\"itemId\":"
            + item
            + "}";
    expect400(purchase, "입력한 내용을 다시 확인해 주세요.");

    mvc.perform(
            post("/trips/{t}/expenses", publicId(trip))
                .cookie(Sessions.login(mvc, kakaoHaram))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("저녁", 1_000, haram, haram)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
  }

  @Test
  @DisplayName("NT41 같은 멱등키로 10번 동시에 등록하면 지출은 한 건이고 모두 같은 ID다")
  void 같은_멱등키로_동시에_등록하면_한_건이다() throws Exception {
    UUID key = UUID.randomUUID();
    Cookie login = Sessions.login(mvc, kakaoHaram);
    String body = body("저녁", 40_000, haram, haram, minji);
    int requests = 10;
    CountDownLatch start = new CountDownLatch(1);
    ExecutorService pool = Executors.newFixedThreadPool(requests);
    try {
      List<Future<MockHttpServletResponse>> results = new ArrayList<>();
      for (int i = 0; i < requests; i++) {
        results.add(
            pool.submit(
                () -> {
                  start.await();
                  return mvc.perform(
                          post("/trips/{t}/expenses", publicId(trip))
                              .cookie(login)
                              .with(csrf())
                              .header("Idempotency-Key", key.toString())
                              .contentType(MediaType.APPLICATION_JSON)
                              .content(body))
                      .andReturn()
                      .getResponse();
                }));
      }
      start.countDown();
      List<Integer> statuses = new ArrayList<>();
      List<Long> ids = new ArrayList<>();
      for (Future<MockHttpServletResponse> result : results) {
        MockHttpServletResponse response = result.get(20, TimeUnit.SECONDS);
        statuses.add(response.getStatus());
        ids.add(((Number) JsonPath.read(response.getContentAsString(), "$.id")).longValue());
      }

      assertThat(statuses).filteredOn(code -> code == 201).hasSize(1);
      assertThat(statuses).filteredOn(code -> code == 200).hasSize(requests - 1);
      assertThat(ids).containsOnly(ids.getFirst());
      assertThat(count("select count(*) from expense where trip_id = ?", trip)).isEqualTo(1);
      assertThat(count("select count(*) from expense_share where expense_id = ?", ids.getFirst()))
          .isEqualTo(2);
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  @DisplayName("NT97 준호를 결제자로 등록한 뒤 준호가 나가도 같은 멱등키로 다시 보내면 처음 지출을 200으로 받는다")
  void 등록한_뒤_결제자가_나가도_같은_멱등키_재시도는_처음_지출이다() throws Exception {
    long junho = fixtures.member(trip, fixtures.user(kakaoHaram + 7), "준호", null);
    UUID key = UUID.randomUUID();
    String body = body("저녁", 30_000, junho, haram, minji, junho);
    long id =
        ((Number)
                JsonPath.read(
                    create(kakaoHaram, key, body)
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(),
                    "$.id"))
            .longValue();
    jdbc.update("update member set left_at = now() where id = ?", junho);

    create(kakaoHaram, key, body)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(id))
        .andExpect(jsonPath("$.payerMemberId").value(junho));
    assertThat(count("select count(*) from expense where trip_id = ?", trip)).isEqualTo(1);
  }

  @Test
  void 같은_멱등키를_다른_방에서_쓰면_400이다() throws Exception {
    UUID key = UUID.randomUUID();
    create(kakaoHaram, key, body("저녁", 1_000, haram, haram)).andExpect(status().isCreated());
    long other = fixtures.trip();
    long me = fixtures.member(other, fixtures.user(kakaoHaram), "하람", null);

    mvc.perform(
            post("/trips/{t}/expenses", publicId(other))
                .cookie(Sessions.login(mvc, kakaoHaram))
                .with(csrf())
                .header("Idempotency-Key", key.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("저녁", 1_000, me, me)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
  }

  @Test
  void 같은_방의_다른_멤버가_같은_멱등키를_쓰면_남의_지출을_돌려주지_않고_400이다() throws Exception {
    UUID key = UUID.randomUUID();
    create(kakaoHaram, key, body("저녁", 1_000, haram, haram)).andExpect(status().isCreated());

    create(kakaoMinji, key, body("저녁", 1_000, haram, haram))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
  }

  @Test
  void 비멤버는_방이_없는_것과_같고_로그인이_없으면_401이다() throws Exception {
    long kakaoOther = kakaoHaram + 3;
    fixtures.user(kakaoOther);

    create(kakaoOther, UUID.randomUUID(), body("저녁", 1_000, haram, haram))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
    mvc.perform(
            post("/trips/{t}/expenses", publicId(trip))
                .with(csrf())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("저녁", 1_000, haram, haram)))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  private ResultActions create(long kakaoUserId, UUID key, String body) throws Exception {
    return mvc.perform(
        post("/trips/{t}/expenses", publicId(trip))
            .cookie(Sessions.login(mvc, kakaoUserId))
            .with(csrf())
            .header("Idempotency-Key", key.toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private void expect400(String body, String message) throws Exception {
    create(kakaoHaram, UUID.randomUUID(), body)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.message").value(message));
  }

  private long count(String sql, long id) {
    return jdbc.queryForObject(sql, Long.class, id);
  }

  static String body(String title, long amountWon, long payer, long... shares) {
    StringBuilder ids = new StringBuilder();
    for (long share : shares) {
      ids.append(ids.isEmpty() ? "" : ",").append(share);
    }
    return "{\"title\":\""
        + title
        + "\",\"amountWon\":"
        + amountWon
        + ",\"payerMemberId\":"
        + payer
        + ",\"shareMemberIds\":["
        + ids
        + "]}";
  }
}
