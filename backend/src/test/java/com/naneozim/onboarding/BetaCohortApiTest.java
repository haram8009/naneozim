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
    join(demo, login());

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
  void 방_멤버의_조회와_참여_응답은_실제_모의_미분류를_구분한다() throws Exception {
    Cookie host = login();
    long real = created(create(host, null));
    long demo = created(create(host, "\"DEMO\""));
    long unclassified = created(create(host, null));
    // 분류가 생기기 전(V16)에 만든 방
    jdbc.update("update trip set beta_cohort = null where id = ?", unclassified);

    for (long trip : new long[] {real, demo, unclassified}) {
      String expected = trip == real ? "REAL" : trip == demo ? "DEMO" : null;
      Cookie guest = login();
      join(trip, guest).andExpect(jsonPath("$.betaCohort").value(expected));
      // 이미 멤버면 200으로 같은 분류를 받는다
      requestJoin(trip, guest)
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.betaCohort").value(expected));
      String path = "/trips/" + TripFixtures.publicId(trip);
      for (Cookie person : new Cookie[] {host, guest}) {
        mvc.perform(get(path).cookie(person))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.trip.betaCohort").value(expected));
        mvc.perform(get(path + "/me/items").cookie(person))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.betaCohort").value(expected));
      }
      mvc.perform(get("/me/trips").cookie(guest))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.trips[0].trip.betaCohort").value(expected));
    }
  }

  @Test
  void 방_멤버가_아니면_분류를_볼_수_없다() throws Exception {
    long demo = created(create(login(), "\"DEMO\""));
    String path = "/trips/" + TripFixtures.publicId(demo);
    String invite = "/invites/" + token(demo);
    Cookie stranger = login();
    Cookie left = login();
    join(demo, left);
    mvc.perform(
            post(path + "/me/leave")
                .cookie(left)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"nextHostMemberId\":null}"))
        .andExpect(status().isNoContent());

    for (Cookie person : new Cookie[] {stranger, left}) {
      for (String hidden : new String[] {path, path + "/me/items"}) {
        hides(mvc.perform(get(hidden).cookie(person)).andExpect(status().isNotFound()));
      }
      hides(mvc.perform(get("/me/trips").cookie(person)).andExpect(status().isOk()));
      hides(mvc.perform(get(invite).cookie(person)).andExpect(status().isOk()));
      hides(mvc.perform(get(invite + "/members").cookie(person)).andExpect(status().isOk()));
    }
    hides(mvc.perform(get(invite)).andExpect(status().isOk()));
    for (String hidden : new String[] {path, path + "/me/items", "/me/trips"}) {
      hides(mvc.perform(get(hidden)).andExpect(status().isUnauthorized()));
    }
  }

  private static void hides(ResultActions result) throws Exception {
    assertThat(result.andReturn().getResponse().getContentAsString())
        .doesNotContain("betaCohort", "DEMO");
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

  @Test
  void 방장과_초대받은_동행자_모두_실제_세번째_여행에서만_추천을_받는다() throws Exception {
    Cookie host = login();
    Cookie guest = login();
    long first = created(create(host, null));
    long second = created(create(host, "\"REAL\""));
    long demo = created(create(host, "\"DEMO\""));
    long third = created(create(host, null));

    for (long trip : new long[] {first, second, demo, third}) {
      join(trip, guest);
      String path = "/trips/" + TripFixtures.publicId(trip);
      for (Cookie person : new Cookie[] {host, guest}) {
        mvc.perform(
                post(path + "/items")
                    .cookie(person)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
              {"category":"PERSONAL","name":"여행필통","quantity":1}
              """))
            .andExpect(status().isCreated());
        var recommendations =
            mvc.perform(
                    post(path + "/me/item-recommendations")
                        .cookie(person)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rows\":[]}"))
                .andExpect(status().isOk());
        if (trip == third) {
          recommendations
              .andExpect(jsonPath("$.items.length()").value(1))
              .andExpect(jsonPath("$.items[0].name").value("여행필통"))
              .andExpect(jsonPath("$.items[0].tripCount").value(3));
        } else {
          recommendations.andExpect(jsonPath("$.items").isEmpty());
        }
      }
    }

    assertThat(
            jdbc.queryForObject(
                """
          select count(*) from item_recommendation r join member m on m.id=r.member_id
          where m.trip_id=?
          """,
                Integer.class,
                demo))
        .isZero();

    LocalDate end = LocalDate.now(ZoneId.of("Asia/Seoul")).minusDays(1);
    jdbc.update("update trip set start_date=?, end_date=? where id=?", end.minusDays(2), end, demo);
    jdbc.update("update member set joined_at=now()-interval '5 days' where trip_id=?", demo);
    for (Cookie person : new Cookie[] {host, guest}) {
      mvc.perform(
              get("/trips/{tripId}/me/favorite-candidates", TripFixtures.publicId(demo))
                  .cookie(person))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.pending").value(false))
          .andExpect(jsonPath("$.manualAvailable").value(false))
          .andExpect(jsonPath("$.items").isEmpty());
    }
  }

  private ResultActions join(long trip, Cookie guest) throws Exception {
    return requestJoin(trip, guest).andExpect(status().isCreated());
  }

  private ResultActions requestJoin(long trip, Cookie guest) throws Exception {
    return mvc.perform(
        post("/invites/{token}/join", token(trip))
            .cookie(guest)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"민지\"}"));
  }

  private String token(long trip) {
    return jdbc.queryForObject("select token from invite where trip_id = ?", String.class, trip);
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
