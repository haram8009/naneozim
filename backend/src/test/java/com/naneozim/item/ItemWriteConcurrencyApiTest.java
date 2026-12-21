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
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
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
  void 필수_짐_추가와_개인에서_필수로_변경이_겹쳐도_두_짐의_값이_생긴다() throws Exception {
    List<ResultActions> responses =
        Concurrent.atOnce(List.of(() -> add(minjiLogin, REQUIRED), this::convertWallet));

    responses.get(0).andExpect(status().isCreated());
    assertWalletConversion(responses.get(1));
    assertPassportValues();
    assertThat(confirmedMembers()).isEmpty();
  }

  @Test
  void 개인_짐_추가와_개인에서_필수로_변경이_겹쳐도_두_짐이_저장된다() throws Exception {
    List<ResultActions> responses =
        Concurrent.atOnce(List.of(() -> add(minjiLogin, PERSONAL), this::convertWallet));

    responses.get(0).andExpect(status().isCreated());
    assertWalletConversion(responses.get(1));
    assertPersonalOwner(minji);
    assertThat(confirmedMembers()).isEmpty();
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

  private ResultActions add(Cookie login, String body) throws Exception {
    return mvc.perform(
        post("/trips/{t}/items", publicId(trip))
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

  private void assertWalletConversion(ResultActions response) throws Exception {
    response
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(wallet))
        .andExpect(jsonPath("$.category").value("REQUIRED"));
    assertThat(itemId("지갑")).isEqualTo(wallet);
    assertThat(values(wallet))
        .containsExactlyInAnyOrder(haram + " 3 120 f CABIN f", minji + " 1 150 t CHECKED f");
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
