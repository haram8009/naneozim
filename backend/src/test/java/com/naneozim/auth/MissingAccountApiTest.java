package com.naneozim.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.support.IntegrationTest;
import com.naneozim.support.LockWaits;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.sql.Connection;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** 세션은 남았는데 계정이 지워진 요청(#467). 계정에 새 기록을 붙이는 요청과 GET /me는 401이고 아무것도 만들지 않는다. */
@IntegrationTest
class MissingAccountApiTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(4_670_000_000L);
  private static final LocalDate START = LocalDate.now(ZoneId.of("Asia/Seoul")).plusDays(9);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired DataSource dataSource;

  TripFixtures fixtures;
  long kakaoId;
  long userId;
  Cookie session;
  long tripId;
  String token;
  String destination;

  @BeforeEach
  void setUp() throws Exception {
    fixtures = new TripFixtures(jdbc);
    kakaoId = KAKAO_IDS.incrementAndGet();
    session = Sessions.login(mvc, kakaoId);
    userId = fixtures.user(kakaoId);
    // 만들어진 방이 있는지 이 이름으로 찾는다
    destination = "계정" + kakaoId;

    long hostKakaoId = KAKAO_IDS.incrementAndGet();
    Cookie host = Sessions.login(mvc, hostKakaoId);
    tripId = fixtures.trip();
    long hostId = fixtures.member(tripId, fixtures.user(hostKakaoId), "하람", null);
    jdbc.update("update trip set host_member_id = ? where id = ?", hostId, tripId);
    token = UUID.randomUUID().toString().replace("-", "");
    jdbc.update(
        "insert into invite (trip_id, token, created_at) values (?, ?, now())", tripId, token);
  }

  @Test
  void 계정이_없으면_내_정보는_401이다() throws Exception {
    deleteAccount();

    expect401(mvc.perform(get("/me").cookie(session)));
  }

  @Test
  void 계정이_없으면_여행방을_만들지_않고_401이다() throws Exception {
    deleteAccount();

    expect401(createTrip());
    assertThat(createdTrips()).isZero();
  }

  @Test
  void 계정이_없으면_참여하지_않고_401이다() throws Exception {
    deleteAccount();

    expect401(join());
    assertThat(membersOfTrip()).isEqualTo(1);
  }

  @Test
  void 계정이_없으면_의견을_저장하지_않고_401이다() throws Exception {
    deleteAccount();

    expect401(sendFeedback());
    assertThat(feedbacks()).isZero();
  }

  @Test
  void 계정이_지워진_뒤_다시_로그인하면_새_계정으로_쓸_수_있다() throws Exception {
    deleteAccount();

    session = Sessions.login(mvc, kakaoId);

    mvc.perform(get("/me").cookie(session)).andExpect(status().isOk());
    createTrip().andExpect(status().isCreated());
    assertThat(fixtures.user(kakaoId)).isNotEqualTo(userId);
  }

  @Test
  void 계정을_지우는_중에_온_여행방_만들기는_기다렸다가_401이다() throws Exception {
    expect401(whileDeletingAccount(this::createTrip));
    assertThat(createdTrips()).isZero();
  }

  @Test
  void 계정을_지우는_중에_온_의견은_기다렸다가_401이다() throws Exception {
    expect401(whileDeletingAccount(this::sendFeedback));
    assertThat(feedbacks()).isZero();
  }

  @Test
  void 계정을_지우는_중에_온_참여는_여행방을_잠그지_않고_기다렸다가_401이다() throws Exception {
    expect401(whileDeletingAccount(this::join));
    assertThat(membersOfTrip()).isEqualTo(1);
  }

  @Test
  void 나갔던_사람의_다시_참여도_계정을_지우는_동안_기다렸다가_401이다() throws Exception {
    // 다시 참여는 member를 새로 넣지 않아 계정 FK 검사가 막아 주지 않는다
    fixtures.member(tripId, userId, "민지", null, Instant.now());

    expect401(whileDeletingAccount(this::join));
    assertThat(membersOfTrip()).isEqualTo(1);
  }

  /** JPA 쓰기 잠금과 같은 세기로 계정 행을 잠그고 여행방을 잠그는 쪽(탈퇴)과 겹친 요청. 요청은 여행방을 잡지 않은 채 기다려야 서로 기다리지 않는다. */
  private ResultActions whileDeletingAccount(Callable<ResultActions> request) throws Exception {
    ExecutorService pool = Executors.newSingleThreadExecutor();
    try (Connection withdrawal = dataSource.getConnection()) {
      withdrawal.setAutoCommit(false);
      try {
        LockWaits.run(
            withdrawal, "select id from app_user where id = " + userId + " for no key update");
        Future<ResultActions> response = pool.submit(request);
        LockWaits.await(jdbc, 1);
        assertThatCode(
                () ->
                    LockWaits.run(
                        withdrawal,
                        "select id from trip where id = " + tripId + " for update nowait"))
            .as("계정을 기다리는 동안 여행방 행을 잡지 않는다")
            .doesNotThrowAnyException();
        LockWaits.run(withdrawal, "delete from member where user_id = " + userId);
        LockWaits.run(withdrawal, "delete from app_user where id = " + userId);
        withdrawal.commit();
        return response.get(20, TimeUnit.SECONDS);
      } finally {
        withdrawal.rollback();
      }
    } finally {
      pool.shutdownNow();
    }
  }

  private void deleteAccount() {
    jdbc.update("delete from app_user where id = ?", userId);
  }

  private ResultActions createTrip() throws Exception {
    return mvc.perform(
        post("/trips")
            .cookie(session)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                """
                {"destination":"%s","route":"DOMESTIC","startDate":"%s","endDate":"%s",
                 "hostName":"민지"}
                """
                    .formatted(destination, START, START.plusDays(2))));
  }

  private ResultActions join() throws Exception {
    return mvc.perform(
        post("/invites/{token}/join", token)
            .cookie(session)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"민지\"}"));
  }

  private ResultActions sendFeedback() throws Exception {
    return mvc.perform(
        post("/feedback")
            .cookie(session)
            .with(csrf())
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"category\":\"BUG\",\"text\":\"글\",\"screen\":\"/\",\"version\":\"1\"}"));
  }

  private static void expect401(ResultActions response) throws Exception {
    response
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  private long createdTrips() {
    return count("select count(*) from trip where destination = ?", destination);
  }

  private long membersOfTrip() {
    return count("select count(*) from member where trip_id = ?", tripId);
  }

  private long feedbacks() {
    return count("select count(*) from feedback where user_id = ?", userId);
  }

  private long count(String sql, Object arg) {
    return jdbc.queryForObject(sql, Long.class, arg);
  }
}
