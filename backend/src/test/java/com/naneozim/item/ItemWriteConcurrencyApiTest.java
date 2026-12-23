package com.naneozim.item;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.support.Concurrent;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
class ItemWriteConcurrencyApiTest {

  private static final String PERSONAL =
      """
      {"category":"PERSONAL","name":"책","weightG":300}
      """;
  private static final String REQUIRED =
      """
      {"category":"REQUIRED","name":"여권","quantity":2,"weightG":80,"location":"ON_BODY"}
      """;

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TransactionTemplate tx;

  long trip;
  long haram;
  long minji;
  long wallet;
  Cookie haramLogin;
  Cookie minjiLogin;

  @BeforeEach
  void setUp() throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    long kakaoHaram = 1_850_000_000L + trip * 10;
    long kakaoMinji = kakaoHaram + 1;
    haram = fixtures.member(trip, fixtures.user(kakaoHaram), "하람", null);
    minji = fixtures.member(trip, fixtures.user(kakaoMinji), "민지", null);
    fixtures.member(trip, fixtures.user(kakaoMinji + 1), "준호", null, Instant.now());
    haramLogin = Sessions.login(mvc, kakaoHaram);
    minjiLogin = Sessions.login(mvc, kakaoMinji);
    add(
            haramLogin,
            """
        {"category":"PERSONAL","name":"지갑","quantity":3,"weightG":120,"location":"CABIN"}
        """)
        .andExpect(status().isCreated());
    wallet = itemId("지갑");
    jdbc.update(
        "update member set confirmed_at = now() where trip_id = ? and left_at is null", trip);
  }

  @ParameterizedTest
  @ValueSource(strings = {PERSONAL, REQUIRED})
  void 짐_추가는_확정을_풀기_전에_여행방_잠금을_기다린다(String body) throws Exception {
    try (var pool = Executors.newSingleThreadExecutor()) {
      var addition =
          tx.execute(
              transaction -> {
                jdbc.queryForObject(
                    "select id from trip where id = ? for update", Long.class, trip);
                int holder = jdbc.queryForObject("select pg_backend_pid()", Integer.class);
                var request = pool.submit(() -> add(minjiLogin, body));
                await()
                    .alias("짐 추가가 여행방 잠금을 기다린다")
                    .atMost(Duration.ofSeconds(10))
                    .until(() -> waitsFor(holder));
                // 옛 순서에서는 요청이 이미 멤버 행을 갱신했으므로 NOWAIT가 실패한다.
                assertThatCode(
                        () ->
                            jdbc.queryForList(
                                "select id from member where trip_id = ? for no key update nowait",
                                Long.class,
                                trip))
                    .as("여행방 잠금을 기다리는 동안 멤버 행을 잡지 않는다")
                    .doesNotThrowAnyException();
                return request;
              });
      addition.get(10, TimeUnit.SECONDS).andExpect(status().isCreated());
    }
  }

  @Test
  @DisplayName("지출처럼 멤버를 ID 순서로 잠그는 중에 필수 짐을 추가해도 교착하지 않는다 (#463)")
  void 필수_짐_추가는_멤버를_ID_순서로_잠근다() throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    long other = fixtures.trip();
    long kakao = 1_860_000_000L + other * 10;
    long earlierUser = fixtures.user(kakao);
    long laterUser = fixtures.user(kakao + 1);
    // 인덱스(trip_id, user_id) 순서와 행이 놓인 순서를 모두 멤버 ID와 반대로 만든다. 갱신이 어느 쪽으로 읽어도 second가 먼저다.
    // 이름은 인덱스에 있어 바꾸면 인덱스도 새 자리를 가리킨다. confirmed_at만 바꾸면(HOT) 옛 순서대로 읽는다
    long first = fixtures.member(other, laterUser, "민지", null);
    long second = fixtures.member(other, earlierUser, "하람", null);
    await()
        .alias("이름을 바꾼 첫 멤버의 행이 뒤에 놓인다")
        .until(
            () -> {
              jdbc.update(
                  "update member set name = case name when '민지' then '민지2' else '민지' end"
                      + " where id = ?",
                  first);
              return jdbc.queryForObject(
                  "select (select ctid from member where id = ?)"
                      + " > (select ctid from member where id = ?)",
                  Boolean.class,
                  first,
                  second);
            });
    jdbc.update("update member set confirmed_at = now() where trip_id = ?", other);
    Cookie login = Sessions.login(mvc, kakao);

    try (var pool = Executors.newSingleThreadExecutor()) {
      var addition =
          tx.execute(
              transaction -> {
                // MemberRepository.lockActiveAll이 첫 행을 잠그고 다음 행으로 가기 전
                lockShared(first);
                int holder = jdbc.queryForObject("select pg_backend_pid()", Integer.class);
                var request = pool.submit(() -> add(login, other, REQUIRED));
                await()
                    .alias("필수 짐 추가가 첫 멤버의 잠금을 기다린다")
                    .atMost(Duration.ofSeconds(10))
                    .until(() -> waitsFor(holder));
                assertThatCode(() -> lockShared(second))
                    .as("필수 짐 추가가 다음 멤버를 먼저 잡고 있지 않다")
                    .doesNotThrowAnyException();
                return request;
              });
      addition.get(10, TimeUnit.SECONDS).andExpect(status().isCreated());
    }
    assertThat(
            jdbc.queryForObject(
                "select count(*) from member where trip_id = ? and confirmed_at is not null",
                Integer.class,
                other))
        .isZero();
  }

  @Test
  @DisplayName("지출 등록이 멤버를 잠근 뒤 필수 짐을 추가해도 교착하지 않고 둘 다 저장된다 (#463)")
  void 지출_등록과_필수_짐_추가가_겹쳐도_둘_다_성공한다() throws Exception {
    // 다른 방의 지출이 같은 멱등키를 커밋하지 않고 쥐고 있으면 등록이 멤버를 잠근 뒤 INSERT에서 멈춘다. 이 방의 trip 행은 잡지 않는다
    TripFixtures fixtures = new TripFixtures(jdbc);
    long other = fixtures.trip();
    long outsider = fixtures.member(other, fixtures.user(1_870_000_000L + other), "지우", null);
    UUID key = UUID.randomUUID();

    try (var pool = Executors.newFixedThreadPool(2)) {
      var requests =
          tx.execute(
              transaction -> {
                transaction.setRollbackOnly();
                jdbc.update(
                    """
                    insert into expense (trip_id, title, amount_won, payer_member_id,
                                         registered_by_member_id, idempotency_key, version,
                                         created_at, updated_at)
                    values (?, '막기', 1, ?, ?, ?, 0, now(), now())
                    """,
                    other,
                    outsider,
                    outsider,
                    key);
                int holder = jdbc.queryForObject("select pg_backend_pid()", Integer.class);
                var expense = pool.submit(() -> addExpense(key));
                await()
                    .alias("지출 등록이 INSERT에서 기다린다")
                    .atMost(Duration.ofSeconds(10))
                    .until(() -> waitsFor(holder));
                var addition = pool.submit(() -> add(minjiLogin, REQUIRED));
                await()
                    .alias("필수 짐 추가가 지출 등록을 기다린다")
                    .atMost(Duration.ofSeconds(10))
                    .until(() -> waitsBehind(holder));
                return List.of(expense, addition);
              });
      requests.get(0).get(10, TimeUnit.SECONDS).andExpect(status().isCreated());
      requests.get(1).get(10, TimeUnit.SECONDS).andExpect(status().isCreated());
    }
    assertPassportValues();
    assertThat(confirmedMembers()).isEmpty();
  }

  @Test
  void 필수_짐_추가와_개인에서_필수로_변경이_겹치면_추가만_성공한다() throws Exception {
    List<ResultActions> responses =
        Concurrent.atOnce(List.of(() -> add(minjiLogin, REQUIRED), this::convertWallet));

    responses.get(0).andExpect(status().isCreated());
    assertWalletConversionRejected(responses.get(1));
    assertPassportValues();
    assertThat(confirmedMembers()).isEmpty();
  }

  @Test
  void 개인_짐_추가와_개인에서_필수로_변경이_겹치면_추가한_사람만_확정이_풀린다() throws Exception {
    List<ResultActions> responses =
        Concurrent.atOnce(List.of(() -> add(minjiLogin, PERSONAL), this::convertWallet));

    responses.get(0).andExpect(status().isCreated());
    assertWalletConversionRejected(responses.get(1));
    assertPersonalOwner(minji);
    assertThat(confirmedMembers()).containsExactly(haram);
  }

  @Test
  void 개인_짐과_필수_짐을_동시에_추가해도_두_짐이_저장된다() throws Exception {
    List<ResultActions> responses =
        Concurrent.atOnce(
            List.of(() -> add(haramLogin, PERSONAL), () -> add(minjiLogin, REQUIRED)));

    responses.get(0).andExpect(status().isCreated());
    responses.get(1).andExpect(status().isCreated());
    assertPersonalOwner(haram);
    assertPassportValues();
    assertThat(confirmedMembers()).isEmpty();
  }

  @Test
  void 개인_짐만_추가하면_부른_멤버의_확정만_풀린다() throws Exception {
    add(minjiLogin, PERSONAL).andExpect(status().isCreated());

    assertThat(confirmedMembers()).containsExactly(haram);
  }

  private boolean waitsFor(int holder) {
    return jdbc.queryForObject(
        """
        select exists (
          select 1 from pg_locks where not granted and ? = any(pg_blocking_pids(pid))
        )
        """,
        Boolean.class,
        holder);
  }

  /** holder를 기다리는 요청을 다시 기다리는 요청이 있는지. */
  private boolean waitsBehind(int holder) {
    return jdbc.queryForObject(
        """
        select exists (
          select 1 from pg_locks a join pg_locks b on a.pid = any(pg_blocking_pids(b.pid))
          where not a.granted and not b.granted and ? = any(pg_blocking_pids(a.pid))
        )
        """,
        Boolean.class,
        holder);
  }

  private ResultActions addExpense(UUID key) throws Exception {
    return mvc.perform(
        post("/trips/{t}/expenses", publicId(trip))
            .cookie(haramLogin)
            .with(csrf())
            .header("Idempotency-Key", key.toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                """
                {"title":"택시","amountWon":30000,"payerMemberId":%d,"shareMemberIds":[%d,%d]}
                """
                    .formatted(haram, haram, minji)));
  }

  private void lockShared(long memberId) {
    jdbc.queryForObject("select id from member where id = ? for share", Long.class, memberId);
  }

  private ResultActions add(Cookie login, String body) throws Exception {
    return add(login, trip, body);
  }

  private ResultActions add(Cookie login, long tripId, String body) throws Exception {
    return mvc.perform(
        post("/trips/{t}/items", publicId(tripId))
            .cookie(login)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private ResultActions convertWallet() throws Exception {
    return mvc.perform(
        patch("/trips/{t}/items/{id}", publicId(trip), wallet)
            .cookie(haramLogin)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"category\":\"REQUIRED\",\"version\":0}"));
  }

  private void assertWalletConversionRejected(ResultActions response) throws Exception {
    response
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    assertThat(itemId("지갑")).isEqualTo(wallet);
    assertThat(values(wallet)).isEmpty();
  }

  private void assertPassportValues() {
    assertThat(values(itemId("여권")))
        .containsExactlyInAnyOrder(haram + " 1 50 t CHECKED f", minji + " 2 80 f ON_BODY f");
  }

  private void assertPersonalOwner(long owner) {
    assertThat(
            jdbc.queryForObject(
                "select owner_member_id from item where id = ? and category = 'PERSONAL'",
                Long.class,
                itemId("책")))
        .isEqualTo(owner);
  }

  private long itemId(String name) {
    return jdbc.queryForObject(
        "select id from item where trip_id = ? and name = ?", Long.class, trip, name);
  }

  private List<String> values(long itemId) {
    return jdbc.queryForList(
        """
        select concat_ws(' ', member_id, quantity, weight_g, weight_estimated, location, checked)
        from required_item_state where item_id = ?
        """,
        String.class,
        itemId);
  }

  private List<Long> confirmedMembers() {
    return jdbc.queryForList(
        "select id from member where trip_id = ? and confirmed_at is not null", Long.class, trip);
  }
}
