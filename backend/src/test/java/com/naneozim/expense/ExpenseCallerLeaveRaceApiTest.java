package com.naneozim.expense;

import static com.naneozim.expense.ExpenseCreateApiTest.body;
import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.Concurrent;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.LockWaits;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 지출을 쓰는 민지 자신의 나가기·내보내기가 그 요청과 겹칠 때(#473). 결제자와 나눌 사람은 모두 하람이라 넣을 멤버만 잠그면 민지의 나가기를 막지 못한다. 넣을 멤버가
 * 나가는 경쟁은 {@link ExpenseLeaveRaceApiTest}가 본다.
 */
@IntegrationTest
class ExpenseCallerLeaveRaceApiTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(4_730_000_000L);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired DataSource dataSource;

  long trip;
  long haram;
  long minji;
  Cookie haramLogin;
  Cookie minjiLogin;

  @BeforeEach
  void setUp() throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    long kakaoHaram = KAKAO_IDS.incrementAndGet();
    long kakaoMinji = KAKAO_IDS.incrementAndGet();
    haram = fixtures.member(trip, fixtures.user(kakaoHaram), "하람", null);
    minji = fixtures.member(trip, fixtures.user(kakaoMinji), "민지", null);
    jdbc.update("update trip set host_member_id = ? where id = ?", haram, trip);
    haramLogin = Sessions.login(mvc, kakaoHaram);
    minjiLogin = Sessions.login(mvc, kakaoMinji);
  }

  @Test
  void 등록이_기다리는_사이_나가면_지출을_만들지_않고_404다() throws Exception {
    expectTripNotFound(departWhileWaiting(() -> create(UUID.randomUUID()), this::leave));
    assertThat(expenses()).isZero();
  }

  @Test
  void 등록이_기다리는_사이_내보내지면_지출을_만들지_않고_404다() throws Exception {
    expectTripNotFound(departWhileWaiting(() -> create(UUID.randomUUID()), this::removeMinji));
    assertThat(expenses()).isZero();
  }

  @Test
  void 같은_키로_다시_보낸_등록은_기다리는_사이_나가도_처음_지출을_200으로_받는다() throws Exception {
    UUID key = UUID.randomUUID();
    long first = id(create(key));

    MockHttpServletResponse retry = departWhileWaiting(() -> create(key), this::leave);

    assertThat(retry.getStatus()).isEqualTo(200);
    assertThat(id(retry)).isEqualTo(first);
    assertThat(expenses()).isEqualTo(1);
  }

  @Test
  void 수정이_기다리는_사이_나가면_지출을_고치지_않고_404다() throws Exception {
    long id = id(create(UUID.randomUUID()));
    expectTripNotFound(departWhileWaiting(() -> edit(id), this::leave));
    assertThat(amount(id)).isEqualTo(30_000);
  }

  @Test
  void 나가기를_기다린_삭제는_지출을_지우지_않고_404다() throws Exception {
    long id = id(create(UUID.randomUUID()));
    List<MockHttpServletResponse> responses =
        inOrder("member", minji, this::leave, () -> deleteExpense(id));
    assertThat(responses.get(0).getStatus()).isEqualTo(204);
    expectTripNotFound(responses.get(1));
    assertThat(expenses()).isEqualTo(1);
  }

  @Test
  void 삭제가_진행_중이면_나가기가_삭제를_기다린다() throws Exception {
    long id = id(create(UUID.randomUUID()));
    // 삭제가 지출 행 앞에 선 뒤 보낸 나가기도 멤버 행에서 기다려야 두 요청이 모두 줄을 선다
    List<MockHttpServletResponse> responses =
        inOrder("expense", id, () -> deleteExpense(id), this::leave);
    assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsExactly(204, 204);
    assertThat(expenses()).isZero();
  }

  @Test
  void 나가기를_기다린_구매한_공용_짐_삭제는_짐과_지출을_지우지_않고_404다() throws Exception {
    long item =
        jdbc.queryForObject(
            """
            insert into item (trip_id, category, name, quantity, weight_estimated, location,
                              checked, needs_purchase, version, created_at, updated_at)
            values (?, 'SHARED', '멀티탭', 1, false, 'CHECKED', false, true, 0, now(), now())
            returning id
            """,
            Long.class,
            trip);
    long id = id(create(UUID.randomUUID()));
    jdbc.update("update expense set item_id = ? where id = ?", item, id);

    List<MockHttpServletResponse> responses =
        inOrder(
            "trip",
            trip,
            this::leave,
            () -> send(delete("/trips/{t}/items/{i}", publicId(trip), item), minjiLogin, ""));

    assertThat(responses.get(0).getStatus()).isEqualTo(204);
    expectTripNotFound(responses.get(1));
    assertThat(expenses()).isEqualTo(1);
    assertThat(jdbc.queryForObject("select count(*) from item where trip_id = ?", Long.class, trip))
        .isEqualTo(1);
  }

  @Test
  void 나가기와_등록_수정_삭제를_20회_동시에_보내도_404면_그대로이고_500이_없다() throws Exception {
    for (int round = 0; round < 20; round++) {
      setUp();
      long edited = id(create(UUID.randomUUID()));
      long deleted = id(create(UUID.randomUUID()));
      List<Integer> statuses =
          Concurrent.atOnce(
                  List.<Callable<MockHttpServletResponse>>of(
                      this::leave,
                      () -> create(UUID.randomUUID()),
                      () -> edit(edited),
                      () -> deleteExpense(deleted)))
              .stream()
              .map(MockHttpServletResponse::getStatus)
              .toList();

      assertThat(statuses.get(0)).isEqualTo(204);
      assertThat(statuses.get(1)).isIn(201, 404);
      assertThat(statuses.get(2)).isIn(200, 404);
      assertThat(statuses.get(3)).isIn(204, 404);
      assertThat(amount(edited)).isEqualTo(statuses.get(2) == 200 ? 50_000 : 30_000);
      assertThat(expenses())
          .isEqualTo(2 + (statuses.get(1) == 201 ? 1 : 0) - (statuses.get(3) == 204 ? 1 : 0));
    }
  }

  /** 민지의 쓰기가 멤버인지 본 뒤 하람의 행 앞에서 기다리는 사이, 민지가 방을 나간 것까지 커밋한다. */
  private MockHttpServletResponse departWhileWaiting(
      Callable<MockHttpServletResponse> write, Callable<MockHttpServletResponse> depart)
      throws Exception {
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try (Connection blocker = dataSource.getConnection()) {
      blocker.setAutoCommit(false);
      try {
        LockWaits.run(blocker, "select id from member where id = " + haram + " for update");
        Future<MockHttpServletResponse> late = pool.submit(write);
        LockWaits.await(jdbc, 1);
        assertThat(pool.submit(depart).get(20, TimeUnit.SECONDS).getStatus()).isEqualTo(204);
        blocker.rollback();
        return late.get(20, TimeUnit.SECONDS);
      } finally {
        blocker.rollback();
      }
    } finally {
      pool.shutdownNow();
    }
  }

  /** 행을 쥔 채 두 요청을 차례로 줄 세운 뒤 놓는다. */
  private List<MockHttpServletResponse> inOrder(
      String table,
      long id,
      Callable<MockHttpServletResponse> first,
      Callable<MockHttpServletResponse> second)
      throws Exception {
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try (Connection blocker = dataSource.getConnection()) {
      blocker.setAutoCommit(false);
      try {
        LockWaits.run(blocker, "select id from " + table + " where id = " + id + " for update");
        Future<MockHttpServletResponse> a = pool.submit(first);
        LockWaits.await(jdbc, 1);
        Future<MockHttpServletResponse> b = pool.submit(second);
        LockWaits.await(jdbc, 2);
        blocker.rollback();
        return List.of(a.get(20, TimeUnit.SECONDS), b.get(20, TimeUnit.SECONDS));
      } finally {
        blocker.rollback();
      }
    } finally {
      pool.shutdownNow();
    }
  }

  private static void expectTripNotFound(MockHttpServletResponse response) throws Exception {
    assertThat(response.getStatus()).isEqualTo(404);
    String code = JsonPath.read(response.getContentAsString(StandardCharsets.UTF_8), "$.code");
    assertThat(code).isEqualTo("TRIP_NOT_FOUND");
  }

  private MockHttpServletResponse leave() throws Exception {
    return send(
        post("/trips/{t}/me/leave", publicId(trip)), minjiLogin, "{\"nextHostMemberId\":null}");
  }

  private MockHttpServletResponse removeMinji() throws Exception {
    return send(delete("/trips/{t}/members/{m}", publicId(trip), minji), haramLogin, "");
  }

  private MockHttpServletResponse create(UUID key) throws Exception {
    return send(
        post("/trips/{t}/expenses", publicId(trip)).header("Idempotency-Key", key.toString()),
        minjiLogin,
        body("택시", 30_000, haram, haram));
  }

  private MockHttpServletResponse edit(long id) throws Exception {
    return send(
        patch("/trips/{t}/expenses/{id}", publicId(trip), id),
        minjiLogin,
        "{\"version\":0,\"amountWon\":50000,\"shareMemberIds\":[%d]}".formatted(haram));
  }

  private MockHttpServletResponse deleteExpense(long id) throws Exception {
    return send(delete("/trips/{t}/expenses/{id}", publicId(trip), id), minjiLogin, "");
  }

  private MockHttpServletResponse send(
      MockHttpServletRequestBuilder request, Cookie login, String body) throws Exception {
    return mvc.perform(
            request
                .cookie(login)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andReturn()
        .getResponse();
  }

  private static long id(MockHttpServletResponse response) throws Exception {
    return ((Number) JsonPath.read(response.getContentAsString(), "$.id")).longValue();
  }

  private long amount(long id) {
    return jdbc.queryForObject("select amount_won from expense where id = ?", Long.class, id);
  }

  private long expenses() {
    return jdbc.queryForObject("select count(*) from expense where trip_id = ?", Long.class, trip);
  }
}
