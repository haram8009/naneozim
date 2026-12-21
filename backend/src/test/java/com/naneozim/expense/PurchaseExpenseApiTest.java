package com.naneozim.expense;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// 구매 지출 등록 (api.md 담당·구매, S21, NT48, NT49, NT64). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class PurchaseExpenseApiTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(1_500_000_000);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  long trip;
  long haram;
  long minji;
  long junho;
  long kakaoHaram;
  long kakaoMinji;
  long kakaoJunho;
  long item;

  @BeforeEach
  void setUp() {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    kakaoHaram = KAKAO_IDS.incrementAndGet();
    kakaoMinji = KAKAO_IDS.incrementAndGet();
    kakaoJunho = KAKAO_IDS.incrementAndGet();
    haram = fixtures.member(trip, fixtures.user(kakaoHaram), "하람", null);
    minji = fixtures.member(trip, fixtures.user(kakaoMinji), "민지", null);
    junho = fixtures.member(trip, fixtures.user(kakaoJunho), "준호", null);
    jdbc.update("update trip set host_member_id = ? where id = ?", haram, trip);
    item = sharedItem(false);
  }

  @Test
  @DisplayName("NT48 '새로 사야 해요' 표시가 없던 공용 짐도 '샀어요'로 등록하고 표시가 함께 켜진다")
  void 샀어요로_구매_지출을_등록하면_201이고_표시가_켜진다() throws Exception {
    UUID key = UUID.randomUUID();
    buy(kakaoMinji, key, 0)
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.itemId").value(item))
        .andExpect(jsonPath("$.itemName").value("멀티탭"));

    assertThat(needsPurchase(item)).isTrue();
    // 같은 멱등키로 다시 보내면 처음 지출을 200으로 돌려준다
    buy(kakaoMinji, key, 0).andExpect(status().isOk()).andExpect(jsonPath("$.itemId").value(item));
    assertThat(count("select count(*) from expense where item_id = ?", item)).isEqualTo(1);
  }

  @Test
  @DisplayName("NT97 구매 지출을 등록한 뒤 결제자가 나가도 같은 멱등키로 다시 보내면 처음 지출을 200으로 받는다")
  void 구매_지출_등록_뒤_결제자가_나가도_같은_멱등키_재시도는_처음_지출이다() throws Exception {
    UUID key = UUID.randomUUID();
    String first =
        buy(kakaoHaram, key, 0)
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    long id = ((Number) JsonPath.read(first, "$.id")).longValue();
    jdbc.update("update member set left_at = now() where id = ?", minji);

    buy(kakaoHaram, key, 0)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(id))
        .andExpect(jsonPath("$.itemId").value(item));
    assertThat(count("select count(*) from expense where item_id = ?", item)).isEqualTo(1);
  }

  @Test
  void 짐_오류는_400_404_409로_거른다() throws Exception {
    long personal = sharedItem(false);
    jdbc.update(
        "update item set category = 'PERSONAL', owner_member_id = ?, visible = true,"
            + " needs_purchase = null where id = ?",
        minji,
        personal);
    create(kakaoMinji, UUID.randomUUID(), purchase(personal, 0))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("공용 짐에서만 할 수 있어요."));
    // 남의 개인 짐은 없는 짐과 같다(NT16)
    create(kakaoHaram, UUID.randomUUID(), purchase(personal, 0))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("ITEM_NOT_FOUND"));
    buy(kakaoHaram, UUID.randomUUID(), 7)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("ITEM_VERSION_CONFLICT"))
        .andExpect(jsonPath("$.latest.id").value(item))
        .andExpect(jsonPath("$.latest.version").value(0));

    buy(kakaoHaram, UUID.randomUUID(), 0).andExpect(status().isCreated());
    buy(kakaoMinji, UUID.randomUUID(), 1)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("PURCHASE_EXPENSE_EXISTS"));
    assertThat(count("select count(*) from expense where trip_id = ?", trip)).isEqualTo(1);
  }

  @Test
  @DisplayName("NT49 다른 키로 같은 짐의 '샀어요'를 10번 동시에 보내면 한 건 201, 나머지 409")
  void 다른_키로_동시에_샀어요를_보내면_한_건만_생긴다() throws Exception {
    Cookie login = Sessions.login(mvc, kakaoJunho);
    List<Callable<MockHttpServletResponse>> calls = new ArrayList<>();
    for (int i = 0; i < 10; i++) {
      calls.add(buy(login, item));
    }

    List<MockHttpServletResponse> responses = concurrently(calls);

    assertThat(responses).filteredOn(r -> r.getStatus() == 201).hasSize(1);
    assertThat(responses)
        .filteredOn(r -> r.getStatus() == 409)
        .hasSize(9)
        .allSatisfy(r -> assertThat(r.getContentAsString()).contains("PURCHASE_EXPENSE_EXISTS"));
    assertThat(count("select count(*) from expense where item_id = ?", item)).isEqualTo(1);
  }

  @Test
  @DisplayName("NT64 '새로 사야 해요' 해제와 '샀어요'를 동시에 보내면 하나만 성공한다")
  void 해제와_샀어요가_동시에_오면_하나만_성공한다() throws Exception {
    Cookie minjiLogin = Sessions.login(mvc, kakaoMinji);
    Cookie junhoLogin = Sessions.login(mvc, kakaoJunho);
    for (int round = 0; round < 20; round++) {
      // 표시가 켜진 짐은 '샀어요'가 version을 올리지 않으므로, 해제가 늦으면 구매 지출 검사가 막는다
      long target = sharedItem(true);
      List<MockHttpServletResponse> responses =
          concurrently(
              List.of(
                  buy(minjiLogin, target),
                  call(
                      junhoLogin,
                      patch("/trips/{t}/items/{i}", publicId(trip), target)
                          .contentType(MediaType.APPLICATION_JSON)
                          .content("{\"version\":0,\"needsPurchase\":false}"))));

      assertThat(responses).filteredOn(r -> r.getStatus() < 300).hasSize(1);
      assertThat(responses).filteredOn(r -> r.getStatus() == 409).hasSize(1);
      // 해제된 짐에 구매 지출이 남지 않는다
      long bought = count("select count(*) from expense where item_id = ?", target);
      assertThat(needsPurchase(target)).isEqualTo(bought == 1);
    }
  }

  @Test
  @DisplayName("NT51 짐 삭제와 '샀어요'가 동시에 와도 교착 없이 짐과 지출이 함께 지워진다")
  void 삭제와_샀어요가_동시에_오면_교착_없이_함께_지워진다() throws Exception {
    Cookie host = Sessions.login(mvc, kakaoHaram);
    Cookie junhoLogin = Sessions.login(mvc, kakaoJunho);
    for (int round = 0; round < 20; round++) {
      long target = sharedItem(true);
      List<MockHttpServletResponse> responses =
          concurrently(
              List.of(
                  buy(junhoLogin, target),
                  call(host, delete("/trips/{t}/items/{i}", publicId(trip), target))));

      assertThat(responses.get(0).getStatus()).isIn(201, 404);
      assertThat(responses.get(1).getStatus()).isEqualTo(204);
      assertThat(count("select count(*) from expense where item_id = ?", target)).isZero();
    }
  }

  private long sharedItem(boolean needsPurchase) {
    return jdbc.queryForObject(
        """
        insert into item (trip_id, category, name, quantity, weight_estimated, location, checked,
                          needs_purchase, version, created_at, updated_at)
        values (?, 'SHARED', '멀티탭', 1, false, 'CHECKED', false, ?, 0, now(), now())
        returning id
        """,
        Long.class,
        trip,
        needsPurchase);
  }

  private ResultActions buy(long kakaoUserId, UUID key, long itemVersion) throws Exception {
    return create(kakaoUserId, key, purchase(item, itemVersion));
  }

  private String purchase(long itemId, long itemVersion) {
    return ExpenseCreateApiTest.body("멀티탭", 20_000, minji, haram, minji, junho)
        .replace("]}", "],\"itemId\":" + itemId + ",\"itemVersion\":" + itemVersion + "}");
  }

  private Callable<MockHttpServletResponse> buy(Cookie login, long itemId) {
    return () -> create(login, UUID.randomUUID(), purchase(itemId, 0)).andReturn().getResponse();
  }

  private Callable<MockHttpServletResponse> call(Cookie login, MockHttpServletRequestBuilder req) {
    return () -> mvc.perform(req.cookie(login).with(csrf())).andReturn().getResponse();
  }

  private ResultActions create(long kakaoUserId, UUID key, String body) throws Exception {
    return create(Sessions.login(mvc, kakaoUserId), key, body);
  }

  private ResultActions create(Cookie login, UUID key, String body) throws Exception {
    return mvc.perform(
        post("/trips/{t}/expenses", publicId(trip))
            .cookie(login)
            .with(csrf())
            .header("Idempotency-Key", key.toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private static List<MockHttpServletResponse> concurrently(
      List<Callable<MockHttpServletResponse>> calls) throws Exception {
    CountDownLatch start = new CountDownLatch(1);
    ExecutorService pool = Executors.newFixedThreadPool(calls.size());
    try {
      List<Future<MockHttpServletResponse>> futures =
          calls.stream().map(call -> pool.submit(() -> afterStart(start, call))).toList();
      start.countDown();
      List<MockHttpServletResponse> responses = new ArrayList<>();
      for (Future<MockHttpServletResponse> future : futures) {
        responses.add(future.get(20, TimeUnit.SECONDS));
      }
      return responses;
    } finally {
      pool.shutdownNow();
    }
  }

  private static <T> T afterStart(CountDownLatch start, Callable<T> call) throws Exception {
    start.await();
    return call.call();
  }

  private boolean needsPurchase(long id) {
    return jdbc.queryForObject("select needs_purchase from item where id = ?", Boolean.class, id);
  }

  private long count(String sql, long id) {
    return jdbc.queryForObject(sql, Long.class, id);
  }
}
