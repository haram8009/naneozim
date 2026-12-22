package com.naneozim.item;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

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
 * 방 나가기와 그 사람의 개인 기록 쓰기가 겹칠 때(#467). 쓰는 쪽이 멤버인지 본 뒤 잠금을 기다리는 사이 나가기가 먼저 커밋되면, 나간 멤버의 기록이 뒤늦게 생긴다.
 * 잠근 뒤 다시 보고 없는 방과 같은 404로 답한다.
 */
@IntegrationTest
class PersonalWriteLeaveRaceApiTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(4_680_000_000L);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired DataSource dataSource;

  long trip;
  long minji;
  Cookie minjiLogin;

  @BeforeEach
  void setUp() throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    long kakaoHaram = KAKAO_IDS.incrementAndGet();
    long kakaoMinji = KAKAO_IDS.incrementAndGet();
    long haram = fixtures.member(trip, fixtures.user(kakaoHaram), "하람", null);
    minji = fixtures.member(trip, fixtures.user(kakaoMinji), "민지", null);
    jdbc.update("update trip set host_member_id = ? where id = ?", haram, trip);
    minjiLogin = Sessions.login(mvc, kakaoMinji);
  }

  @Test
  void 나가기를_기다린_개인_짐_추가는_짐을_만들지_않고_404다() throws Exception {
    // 나가기의 trip 잠금(FOR NO KEY UPDATE)은 개인 짐 추가의 FOR KEY SHARE와 부딪치지 않아, 둘은 멤버 행에서 만난다
    expectTripNotFound(afterLeave("member", minji, this::addPersonal));
    assertThat(personalItems()).isZero();
  }

  @Test
  void 나가기를_기다린_필수_짐_추가는_짐과_내_값을_만들지_않고_404다() throws Exception {
    expectTripNotFound(afterLeave("trip", trip, this::addRequired));
    assertThat(requiredStates()).isZero();
    assertThat(count("select count(*) from item where trip_id = ?", trip)).isZero();
  }

  @Test
  void 나가기를_기다린_수하물_저장은_허용량을_만들지_않고_404다() throws Exception {
    expectTripNotFound(afterLeave("member", minji, this::saveBaggage));
    assertThat(baggage()).isZero();
  }

  @Test
  void 나가기와_개인_기록_쓰기를_20회_동시에_보내도_404면_기록이_없고_500이_없다() throws Exception {
    for (int round = 0; round < 20; round++) {
      setUp();
      List<MockHttpServletResponse> responses =
          Concurrent.atOnce(
              List.<Callable<MockHttpServletResponse>>of(
                  this::leave, this::addPersonal, this::addRequired, this::saveBaggage));

      assertThat(responses.get(0).getStatus()).isEqualTo(204);
      assertThat(responses.get(1).getStatus()).isIn(201, 404);
      assertThat(responses.get(2).getStatus()).isIn(201, 404);
      assertThat(responses.get(3).getStatus()).isIn(200, 404);
      assertThat(personalItems()).isEqualTo(responses.get(1).getStatus() == 201 ? 1 : 0);
      assertThat(requiredStates()).isEqualTo(responses.get(2).getStatus() == 201 ? 1 : 0);
      assertThat(baggage()).isEqualTo(responses.get(3).getStatus() == 200 ? 1 : 0);
    }
  }

  /** 행을 쥔 채 나가기, 쓰기 순서로 그 앞에 세운 뒤 놓는다. 쓰기는 나가기가 커밋되기 전에 멤버인지 봤다. */
  private MockHttpServletResponse afterLeave(
      String table, long id, Callable<MockHttpServletResponse> write) throws Exception {
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try (Connection blocker = dataSource.getConnection()) {
      blocker.setAutoCommit(false);
      try {
        LockWaits.run(blocker, "select id from " + table + " where id = " + id + " for update");
        Future<MockHttpServletResponse> leave = pool.submit(this::leave);
        LockWaits.await(jdbc, 1);
        Future<MockHttpServletResponse> late = pool.submit(write);
        LockWaits.await(jdbc, 2);
        blocker.rollback();
        assertThat(leave.get(20, TimeUnit.SECONDS).getStatus()).isEqualTo(204);
        return late.get(20, TimeUnit.SECONDS);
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
    return send(post("/trips/{t}/me/leave", publicId(trip)), "{\"nextHostMemberId\":null}");
  }

  private MockHttpServletResponse addPersonal() throws Exception {
    return send(
        post("/trips/{t}/items", publicId(trip)),
        "{\"category\":\"PERSONAL\",\"name\":\"책\",\"weightG\":300}");
  }

  private MockHttpServletResponse addRequired() throws Exception {
    return send(
        post("/trips/{t}/items", publicId(trip)), "{\"category\":\"REQUIRED\",\"name\":\"여권\"}");
  }

  private MockHttpServletResponse saveBaggage() throws Exception {
    return send(
        put("/trips/{t}/me/baggage", publicId(trip)),
        "{\"noFlight\":false,\"cabinAllowanceG\":10000,\"checkedAllowanceG\":15000}");
  }

  private MockHttpServletResponse send(MockHttpServletRequestBuilder request, String body)
      throws Exception {
    return mvc.perform(
            request
                .cookie(minjiLogin)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andReturn()
        .getResponse();
  }

  private long personalItems() {
    return count("select count(*) from item where owner_member_id = ?", minji);
  }

  private long requiredStates() {
    return count("select count(*) from required_item_state where member_id = ?", minji);
  }

  private long baggage() {
    return count("select count(*) from member_baggage where member_id = ?", minji);
  }

  private long count(String sql, long id) {
    return jdbc.queryForObject(sql, Long.class, id);
  }
}
