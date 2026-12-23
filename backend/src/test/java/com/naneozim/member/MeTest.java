package com.naneozim.member;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// GET /me (api.md 여행방·초대·참여, S3). 사이트를 열면 마지막으로 연 방으로 보낸다
@IntegrationTest
class MeTest {

  private static final Instant EARLIER = Instant.parse("2026-12-10T01:00:00Z");
  private static final Instant LATER = Instant.parse("2026-12-10T02:00:00Z");

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  TripFixtures fixtures;

  @BeforeEach
  void setUp() {
    fixtures = new TripFixtures(jdbc);
  }

  @Test
  @DisplayName("NT75 두 방에 참여한 사람이 B방을 나중에 열었으면 lastTripId는 B방이다")
  void 가장_늦게_연_방을_준다() throws Exception {
    long me = fixtures.user(7501);
    long a = fixtures.trip();
    long b = fixtures.trip();
    fixtures.member(a, me, "하람", EARLIER);
    fixtures.member(b, me, "하람", LATER);

    me(7501)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.lastTripId").value(TripFixtures.publicId(b)));
  }

  @Test
  @DisplayName("NT75 참여한 방이 없으면 lastTripId는 null이다")
  void 참여한_방이_없으면_null이다() throws Exception {
    fixtures.user(7502);

    me(7502)
        .andExpect(status().isOk())
        // 키를 빼지 않고 null로 보낸다(명세 required, nullable)
        .andExpect(content().json("{\"lastTripId\":null,\"email\":null}", JsonCompareMode.STRICT));
  }

  @Test
  @DisplayName("NT75 참여한 방에서 모두 나갔으면 lastTripId는 null이다")
  void 모두_나갔으면_null이다() throws Exception {
    long me = fixtures.user(7503);
    fixtures.member(fixtures.trip(), me, "하람", LATER, LATER);
    fixtures.member(fixtures.trip(), me, "하람", EARLIER, LATER);

    me(7503).andExpect(status().isOk()).andExpect(jsonPath("$.lastTripId").isEmpty());
  }

  @Test
  void 나간_방은_더_늦게_열었어도_건너뛴다() throws Exception {
    long me = fixtures.user(7504);
    long stay = fixtures.trip();
    fixtures.member(stay, me, "하람", EARLIER);
    fixtures.member(fixtures.trip(), me, "하람", LATER, LATER);

    me(7504).andExpect(jsonPath("$.lastTripId").value(TripFixtures.publicId(stay)));
  }

  @Test
  void 닫힌_방은_더_늦게_열었어도_건너뛴다() throws Exception {
    long me = fixtures.user(7505);
    long open = fixtures.trip();
    fixtures.member(open, me, "하람", EARLIER);
    fixtures.member(fixtures.trip(LATER), me, "하람", LATER);

    me(7505).andExpect(jsonPath("$.lastTripId").value(TripFixtures.publicId(open)));
  }

  @Test
  void 닫힌_방뿐이면_null이다() throws Exception {
    long me = fixtures.user(7506);
    fixtures.member(fixtures.trip(LATER), me, "하람", LATER);

    me(7506).andExpect(jsonPath("$.lastTripId").isEmpty());
  }

  @Test
  void 연_적이_없는_방은_연_적이_있는_방보다_뒤다() throws Exception {
    long me = fixtures.user(7507);
    long opened = fixtures.trip();
    fixtures.member(fixtures.trip(), me, "하람", null);
    fixtures.member(opened, me, "하람", EARLIER);
    fixtures.member(fixtures.trip(), me, "하람", null);

    me(7507).andExpect(jsonPath("$.lastTripId").value(TripFixtures.publicId(opened)));
  }

  @Test
  void 연_적이_없는_방만_있으면_나중에_참여한_방이다() throws Exception {
    long me = fixtures.user(7508);
    long first = fixtures.trip();
    long second = fixtures.trip();
    fixtures.member(first, me, "하람", null);
    jdbc.update("update member set joined_at = now() - interval '1 day' where trip_id = ?", first);
    fixtures.member(second, me, "하람", null);

    me(7508).andExpect(jsonPath("$.lastTripId").value(TripFixtures.publicId(second)));
  }

  @Test
  void 다른_사람이_더_늦게_연_방은_보이지_않는다() throws Exception {
    long me = fixtures.user(7509);
    long other = fixtures.user(7510);
    long mine = fixtures.trip();
    long others = fixtures.trip();
    fixtures.member(mine, me, "하람", EARLIER);
    fixtures.member(others, other, "민수", LATER);
    // 같은 방의 다른 멤버가 더 늦게 열어도 내 기록만 본다
    long shared = fixtures.trip();
    fixtures.member(shared, me, "하람", EARLIER.minusSeconds(60));
    fixtures.member(shared, other, "민수", LATER.plusSeconds(60));

    me(7509).andExpect(jsonPath("$.lastTripId").value(TripFixtures.publicId(mine)));
    me(7511).andExpect(jsonPath("$.lastTripId").isEmpty());
  }

  @Test
  void 로그인하지_않으면_401_UNAUTHENTICATED이다() throws Exception {
    mvc.perform(get("/me"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
        .andExpect(jsonPath("$.message").value("로그인이 필요해요."));
  }

  private ResultActions me(long kakaoUserId) throws Exception {
    Cookie session = Sessions.login(mvc, kakaoUserId);
    return mvc.perform(get("/me").cookie(session));
  }
}
