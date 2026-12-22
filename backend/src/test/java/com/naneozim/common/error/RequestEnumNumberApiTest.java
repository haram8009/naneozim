package com.naneozim.common.error;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 요청 본문의 enum은 명세(openapi.yaml)대로 문자열 이름만 받는다. 숫자를 순서로 읽지 않는다(#402)
@IntegrationTest
class RequestEnumNumberApiTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(1_000_402_000);
  private static final String TODAY = LocalDate.now(ZoneId.of("Asia/Seoul")).toString();

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  private long trip;
  private long kakao;

  @BeforeEach
  void setUp() {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    kakao = 90_000 + trip * 10 + 1;
    fixtures.member(trip, fixtures.user(kakao), "하람", null);
  }

  @Test
  void 여행방을_만들_때_경로에_숫자를_보내면_400이고_방이_생기지_않는다() throws Exception {
    for (String route : new String[] {"1", "\"1\"", "0"}) {
      long user = KAKAO_IDS.incrementAndGet();
      String body =
          """
          {"destination":"부산","route":%s,"startDate":"%s","endDate":"%s","hostName":"민지"}
          """
              .formatted(route, TODAY, TODAY);
      invalid(send(post("/trips"), user, body));
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from member m join app_user u on u.id = m.user_id"
                      + " where u.kakao_user_id = ?",
                  Integer.class,
                  user))
          .isZero();
    }
  }

  @Test
  void 초기_짐_추천을_부를_때_경로에_숫자를_보내면_400이다() throws Exception {
    for (String route : new String[] {"1", "\"0\""}) {
      String body =
          """
          {"destination":"오사카","route":%s,"startDate":"%s","endDate":"%s"}
          """
              .formatted(route, TODAY, TODAY);
      invalid(send(post("/packing-suggestions"), KAKAO_IDS.incrementAndGet(), body));
    }
  }

  @Test
  void 짐을_추가할_때_분류나_위치에_숫자를_보내면_400이고_짐이_생기지_않는다() throws Exception {
    for (String body :
        new String[] {
          "{\"category\":2,\"name\":\"책\"}",
          "{\"category\":\"2\",\"name\":\"책\"}",
          "{\"category\":\"PERSONAL\",\"name\":\"책\",\"location\":1}",
        }) {
      invalid(send(post("/trips/{t}/items", publicId(trip)), kakao, body));
    }
    assertThat(
            jdbc.queryForObject("select count(*) from item where trip_id = ?", Integer.class, trip))
        .isZero();
  }

  @Test
  void 짐을_고칠_때_위치나_분류에_숫자를_보내면_400이고_짐이_바뀌지_않는다() throws Exception {
    String created =
        send(
                post("/trips/{t}/items", publicId(trip)),
                kakao,
                "{\"category\":\"PERSONAL\",\"name\":\"책\"}")
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    long id = Long.parseLong(created.replaceAll("(?s).*\"id\":(\\d+).*", "$1"));
    String before = row(id);
    for (String body :
        new String[] {"{\"version\":0,\"location\":0}", "{\"version\":0,\"category\":1}"}) {
      invalid(send(patch("/trips/{t}/items/{i}", publicId(trip), id), kakao, body));
    }
    assertThat(row(id)).isEqualTo(before).endsWith(":PERSONAL:0");
  }

  @Test
  void 문자열_이름은_그대로_받는다() throws Exception {
    send(
            post("/trips/{t}/items", publicId(trip)),
            kakao,
            "{\"category\":\"PERSONAL\",\"name\":\"책\",\"location\":\"CABIN\"}")
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.location").value("CABIN"));
  }

  private ResultActions send(
      org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
      long kakaoUserId,
      String body)
      throws Exception {
    return mvc.perform(
        request
            .cookie(Sessions.login(mvc, kakaoUserId))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private String row(long id) {
    return jdbc.queryForObject(
        "select coalesce(location, '-') || ':' || category || ':' || version from item where id = ?",
        String.class,
        id);
  }

  private static void invalid(ResultActions result) throws Exception {
    result
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.message").value("입력한 내용을 다시 확인해 주세요."));
  }
}
