package com.naneozim.item;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** 짐을 쓰는 민지 자신의 나가기·내보내기가 그 요청과 겹칠 때(#484). 하람의 멤버 ID가 민지보다 앞이다. */
@IntegrationTest
class ItemCallerLeaveRaceApiTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(4_840_000_000L);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired DataSource dataSource;

  long trip;
  long haram;
  long minji;
  long tent;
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
    tent = add("SHARED", "텐트");
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void 담당자_정하기가_기다리는_사이_나가거나_내보내지면_404다(boolean leaves) throws Exception {
    String before = row(tent);
    expectTripNotFound(departWhileWaiting(() -> assign(minjiLogin, tent, haram), leaves));
    assertThat(row(tent)).isEqualTo(before);
  }

  @Test
  void 담당자를_바꾸는_수정이_기다리는_사이_나가면_404다() throws Exception {
    String before = row(tent);
    expectTripNotFound(departWhileWaiting(() -> edit(tent, "\"assigneeMemberId\":" + haram), true));
    assertThat(row(tent)).isEqualTo(before);
  }

  @Test
  void 담당자가_있는_공용_짐_추가가_기다리는_사이_나가면_404다() throws Exception {
    expectTripNotFound(
        departWhileWaiting(
            () ->
                write(
                    "/items",
                    "{\"category\":\"SHARED\",\"name\":\"버너\",\"assigneeMemberId\":" + haram + "}"),
            true));
    assertThat(count("item where name = '버너' and trip_id = ?", trip)).isZero();
  }

  /** 공용·개인 짐의 재전송은 나가기를 기다리지 않아(FOR KEY SHARE) 나가기 전의 조회와 같다. 기다리는 것은 필수 짐뿐이다. */
  @Test
  void 나가기를_기다린_필수_짐_추가_재전송은_짐을_보여_주지_않고_404다() throws Exception {
    String key = UUID.randomUUID().toString();
    Callable<MockHttpServletResponse> create =
        () ->
            mvc.perform(
                    post(path("/items"))
                        .cookie(minjiLogin)
                        .with(csrf())
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(item("REQUIRED", "수건")))
                .andReturn()
                .getResponse();
    assertThat(create.call().getStatus()).isEqualTo(201);
    List<MockHttpServletResponse> responses = inOrder("trip", trip, this::leave, create);
    assertThat(responses.get(0).getStatus()).isEqualTo(204);
    expectTripNotFound(responses.get(1));
  }

  @ParameterizedTest
  @ValueSource(strings = {"SHARED", "PERSONAL", "REQUIRED"})
  void 나가기를_기다린_이름_수정은_짐을_바꾸지_않고_404다(String category) throws Exception {
    long item = add(category, "수건");
    String before = row(item);
    List<MockHttpServletResponse> responses =
        inOrder("trip", trip, this::leave, () -> edit(item, "\"name\":\"담요\""));
    assertThat(responses.get(0).getStatus()).isEqualTo(204);
    expectTripNotFound(responses.get(1));
    assertThat(row(item)).isEqualTo(before);
  }

  @ParameterizedTest
  @ValueSource(strings = {"SHARED", "PERSONAL", "REQUIRED"})
  void 나가기를_기다린_체크는_짐을_바꾸지_않고_404다(String category) throws Exception {
    long item = add(category, "수건");
    String before = row(item);
    List<MockHttpServletResponse> responses =
        inOrder("member", minji, this::leave, () -> check(item));
    assertThat(responses.get(0).getStatus()).isEqualTo(204);
    expectTripNotFound(responses.get(1));
    assertThat(row(item)).isEqualTo(before);
  }

  @Test
  void 공용_짐_수정이_진행_중이면_나가기가_수정을_기다린다() throws Exception {
    // 수정이 짐 행 앞에 선 뒤 보낸 나가기도 멤버 행에서 기다려야 두 요청이 모두 줄을 선다
    List<MockHttpServletResponse> responses =
        inOrder("item", tent, () -> edit(tent, "\"quantity\":5"), this::leave);
    assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsExactly(200, 204);
  }

  @ParameterizedTest
  @ValueSource(strings = {"PERSONAL", "REQUIRED"})
  void 공용_짐이_아닌_짐의_지출_등록은_그_짐의_수정과_교착하지_않는다(String category) throws Exception {
    long item = add(category, "수건");
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try (Connection blocker = dataSource.getConnection()) {
      blocker.setAutoCommit(false);
      try {
        LockWaits.run(blocker, "select id from item where id = " + item + " for update");
        Future<MockHttpServletResponse> edit = pool.submit(() -> edit(item, "\"quantity\":5"));
        LockWaits.await(jdbc, 1);
        Future<MockHttpServletResponse> buy = pool.submit(() -> buy(item));
        await().until(() -> buy.isDone() || waiting() >= 2);
        blocker.rollback();
        assertThat(edit.get(20, TimeUnit.SECONDS).getStatus()).isEqualTo(200);
        assertThat(buy.get(20, TimeUnit.SECONDS).getStatus()).isEqualTo(400);
      } finally {
        blocker.rollback();
      }
    } finally {
      pool.shutdownNow();
    }
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void 나가기나_내보내기와_짐_쓰기를_20회_동시에_보내도_404면_그대로이고_500이_없다(boolean leaves) throws Exception {
    for (int round = 0; round < 20; round++) {
      setUp();
      long edited = add("SHARED", "버너");
      long assigned = add("SHARED", "랜턴");
      long checked = add("SHARED", "의자");
      long taken = add("SHARED", "돗자리");
      long mine = add("PERSONAL", "수건");
      List<Integer> statuses =
          Concurrent.atOnce(
                  List.<Callable<MockHttpServletResponse>>of(
                      () -> depart(leaves),
                      () -> edit(edited, "\"name\":\"코펠\",\"assigneeMemberId\":" + haram),
                      () -> assign(minjiLogin, assigned, haram),
                      () -> check(checked),
                      () -> edit(mine, "\"quantity\":5"),
                      () -> assign(haramLogin, taken, minji),
                      () -> buy(mine),
                      // 모든 멤버를 ID 순서로 잠근다
                      () -> send(haramLogin, post(path("/items")), item("REQUIRED", "여권"))))
              .stream()
              .map(MockHttpServletResponse::getStatus)
              .toList();

      assertThat(statuses.get(0)).isEqualTo(204);
      assertThat(statuses.subList(1, 5)).isSubsetOf(200, 404);
      assertThat(statuses.get(5)).isIn(200, 400);
      assertThat(statuses.get(6)).isIn(400, 404);
      assertThat(statuses.get(7)).isEqualTo(201);
      assertThat(version(edited)).isEqualTo(statuses.get(1) == 200 ? 1 : 0);
      assertThat(version(assigned)).isEqualTo(statuses.get(2) == 200 ? 1 : 0);
      assertThat(version(mine)).isEqualTo(statuses.get(4) == 200 ? 1 : 0);
      assertThat(count("item where assignee_member_id = ?", minji)).isZero();
    }
  }

  /** 민지의 쓰기가 하람의 멤버 행 앞에서 기다리는 사이, 민지가 방을 나간 것까지 커밋한다. */
  private MockHttpServletResponse departWhileWaiting(
      Callable<MockHttpServletResponse> write, boolean leaves) throws Exception {
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try (Connection blocker = dataSource.getConnection()) {
      blocker.setAutoCommit(false);
      try {
        LockWaits.run(blocker, "select id from member where id = " + haram + " for update");
        Future<MockHttpServletResponse> late = pool.submit(write);
        LockWaits.await(jdbc, 1);
        assertThat(pool.submit(() -> depart(leaves)).get(20, TimeUnit.SECONDS).getStatus())
            .isEqualTo(204);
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
    String body = response.getContentAsString(StandardCharsets.UTF_8);
    assertThat(response.getStatus()).as(body).isEqualTo(404);
    assertThat((String) JsonPath.read(body, "$.code")).isEqualTo("TRIP_NOT_FOUND");
  }

  private MockHttpServletResponse depart(boolean leaves) throws Exception {
    return leaves
        ? leave()
        : send(haramLogin, delete("/trips/{t}/members/{m}", publicId(trip), minji), "");
  }

  private MockHttpServletResponse leave() throws Exception {
    return write("/me/leave", "{\"nextHostMemberId\":null}");
  }

  private long add(String category, String name) throws Exception {
    return ((Number)
            JsonPath.read(write("/items", item(category, name)).getContentAsString(), "$.id"))
        .longValue();
  }

  private static String item(String category, String name) {
    return "{\"category\":\"%s\",\"name\":\"%s\"}".formatted(category, name);
  }

  private MockHttpServletResponse edit(long item, String fields) throws Exception {
    return send(minjiLogin, patch(path("/items/" + item)), "{\"version\":0," + fields + "}");
  }

  private MockHttpServletResponse assign(Cookie login, long item, long assignee) throws Exception {
    return send(
        login,
        post(path("/items/" + item + "/assignee")),
        "{\"version\":0,\"assigneeMemberId\":" + assignee + "}");
  }

  private MockHttpServletResponse check(long item) throws Exception {
    return write("/items/" + item + "/check", "{\"version\":0,\"checked\":true}");
  }

  private MockHttpServletResponse buy(long item) throws Exception {
    return write(
        "/expenses",
        """
        {"title":"구매","amountWon":30000,"payerMemberId":%d,"shareMemberIds":[%d],
         "itemId":%d,"itemVersion":0}
        """
            .formatted(haram, haram, item));
  }

  private String path(String rest) {
    return "/trips/" + publicId(trip) + rest;
  }

  private MockHttpServletResponse write(String rest, String body) throws Exception {
    return send(minjiLogin, post(path(rest)), body);
  }

  private MockHttpServletResponse send(
      Cookie login, MockHttpServletRequestBuilder request, String body) throws Exception {
    return mvc.perform(
            request
                .cookie(login)
                .with(csrf())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andReturn()
        .getResponse();
  }

  private long version(long item) {
    return jdbc.queryForObject("select version from item where id = ?", Long.class, item);
  }

  /** 짐 행과 멤버별 값 행 전체. 같으면 아무것도 저장되지 않은 것이다. */
  private String row(long item) {
    return jdbc.queryForObject(
        """
        select i::text || coalesce((select string_agg(s::text, ',' order by s.member_id)
                                    from required_item_state s where s.item_id = i.id), '')
        from item i where i.id = ?
        """,
        String.class,
        item);
  }

  private long waiting() {
    return count(
        "pg_stat_activity where datname = current_database() and wait_event_type = 'Lock'");
  }

  private long count(String sql, Object... args) {
    return jdbc.queryForObject("select count(*) from " + sql, Long.class, args);
  }
}
