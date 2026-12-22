package com.naneozim.onboarding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 여행방의 실제·모의 분류(베타 W2, GitHub #338, log 12/22). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class BetaCohortApiTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(1_338_000_000);
  private static final LocalDate START = LocalDate.now(ZoneId.of("Asia/Seoul")).plusDays(9);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  @Test
  void 같은_사용자가_실제_방과_모의_방을_따로_만들고_생략하면_실제_방이다() throws Exception {
    Cookie haram = login();

    long demo = created(create(haram, "\"DEMO\""));
    long real = created(create(haram, "\"REAL\""));
    long omitted = created(create(haram, null));

    assertThat(cohort(demo)).isEqualTo("DEMO");
    assertThat(cohort(real)).isEqualTo("REAL");
    assertThat(cohort(omitted)).as("일반 생성").isEqualTo("REAL");
  }

  @Test
  void 초대로_참여한_사람은_방의_분류를_따르고_분류는_바뀌지_않는다() throws Exception {
    long demo = created(create(login(), "\"DEMO\""));
    String token =
        jdbc.queryForObject("select token from invite where trip_id = ?", String.class, demo);

    mvc.perform(
            post("/invites/{token}/join", token)
                .cookie(login())
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"민지\"}"))
        .andExpect(status().isCreated());

    assertThat(
            jdbc.queryForObject(
                "select count(*) from member where trip_id = ? and left_at is null",
                Integer.class,
                demo))
        .isEqualTo(2);
    assertThat(cohort(demo)).isEqualTo("DEMO");
  }

  @Test
  void 모의_방이어도_멤버가_아니면_방을_찾을_수_없다() throws Exception {
    long demo = created(create(login(), "\"DEMO\""));
    Cookie stranger = login();

    String demoBody =
        mvc.perform(get("/trips/{tripId}", TripFixtures.publicId(demo)).cookie(stranger))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"))
            .andReturn()
            .getResponse()
            .getContentAsString();
    String missingBody =
        mvc.perform(get("/trips/{tripId}", "AAAAAAAAAAAA").cookie(stranger))
            .andExpect(status().isNotFound())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(demoBody).as("없는 방과 같은 응답").isEqualTo(missingBody);
  }

  @Test
  void 정하지_않은_분류는_받지_않고_방을_만들지_않는다() throws Exception {
    Cookie haram = login();
    long before = jdbc.queryForObject("select count(*) from trip", Long.class);

    for (String bad : new String[] {"\"TEST\"", "\"demo\"", "\"\""}) {
      create(haram, bad)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }
    assertThat(jdbc.queryForObject("select count(*) from trip", Long.class)).isEqualTo(before);
  }

  private ResultActions create(Cookie person, String betaCohort) throws Exception {
    String cohort = betaCohort == null ? "" : ",\"betaCohort\":" + betaCohort;
    return mvc.perform(
        post("/trips")
            .cookie(person)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                """
                {"destination":"오사카","route":"INTERNATIONAL","startDate":"%s",
                 "endDate":"%s","hostName":"하람"%s}
                """
                    .formatted(START, START.plusDays(3), cohort)));
  }

  private long created(ResultActions result) throws Exception {
    String body =
        result.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    return TripFixtures.adopt(jdbc, JsonPath.read(body, "$.tripId"));
  }

  private String cohort(long tripId) {
    return jdbc.queryForObject("select beta_cohort from trip where id = ?", String.class, tripId);
  }

  private Cookie login() throws Exception {
    return Sessions.login(mvc, KAKAO_IDS.incrementAndGet());
  }
}
