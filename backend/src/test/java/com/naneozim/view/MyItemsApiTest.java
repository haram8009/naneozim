package com.naneozim.view;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

// 내 짐 (api.md 짐 GET /me/items, S8). 반입 판정·무게 합계·확정은 #30에서 덧붙였다. 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class MyItemsApiTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  long trip;
  long haram;
  long minji;
  long kakaoHaram;
  long kakaoMinji;

  @BeforeEach
  void setUp() {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    kakaoHaram = 70_000 + trip * 10 + 1;
    kakaoMinji = kakaoHaram + 1;
    haram = fixtures.member(trip, fixtures.user(kakaoHaram), "하람", null);
    minji = fixtures.member(trip, fixtures.user(kakaoMinji), "민지", null);
  }

  @Test
  @DisplayName("NT34 내 짐에는 내 개인 짐, 필수 짐의 내 값, 내가 가져가는 공용 짐만 보인다")
  void 내_짐에는_내_것만_보인다() throws Exception {
    long myPersonal = create(kakaoHaram, "{\"category\":\"PERSONAL\",\"name\":\"충전기\"}");
    long required = create(kakaoMinji, "{\"category\":\"REQUIRED\",\"name\":\"여권\"}");
    long myShared =
        create(
            kakaoMinji,
            "{\"category\":\"SHARED\",\"name\":\"멀티탭\",\"assigneeMemberId\":" + haram + "}");
    create(kakaoMinji, "{\"category\":\"PERSONAL\",\"name\":\"일기장\",\"visible\":true}");
    create(
        kakaoMinji, "{\"category\":\"SHARED\",\"name\":\"우산\",\"assigneeMemberId\":" + minji + "}");
    create(kakaoMinji, "{\"category\":\"SHARED\",\"name\":\"드라이기\"}");
    mvc.perform(
            post("/trips/{t}/items/{id}/check", trip, required)
                .cookie(Sessions.login(mvc, kakaoMinji))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"checked\":true}"))
        .andExpect(status().isOk());

    mvc.perform(get("/trips/{t}/me/items", trip).cookie(Sessions.login(mvc, kakaoHaram)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(3))
        .andExpect(
            jsonPath("$.items[*].item.id")
                .value(
                    Matchers.containsInAnyOrder((int) myShared, (int) required, (int) myPersonal)))
        .andExpect(jsonPath("$.items[?(@.item.id == " + required + ")].item.checked").value(false))
        .andExpect(jsonPath("$.items[*].item.name").value(Matchers.not(Matchers.hasItem("일기장"))))
        .andExpect(
            jsonPath("$.items[?(@.item.id == " + myPersonal + ")].carriage.CABIN.result")
                .value("NOT_REQUIRED"))
        .andExpect(jsonPath("$.baggage").isEmpty())
        .andExpect(jsonPath("$.bag.cabinTotalG").value(0))
        .andExpect(jsonPath("$.confirmedAt").isEmpty())
        .andExpect(jsonPath("$.confirmBlockers[0].type").value("BAGGAGE_MISSING"))
        .andExpect(jsonPath("$.confirmWarnings").isEmpty());
  }

  @Test
  void 짐이_없으면_빈_목록이다() throws Exception {
    mvc.perform(get("/trips/{t}/me/items", trip).cookie(Sessions.login(mvc, kakaoHaram)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items").isEmpty());
  }

  @Test
  void 멤버가_아니면_404_로그인이_없으면_401이다() throws Exception {
    long stranger = kakaoHaram + 5;
    new TripFixtures(jdbc).user(stranger);

    mvc.perform(get("/trips/{t}/me/items", trip).cookie(Sessions.login(mvc, stranger)))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
    mvc.perform(get("/trips/{t}/me/items", trip)).andExpect(status().isUnauthorized());
  }

  private long create(long kakaoUserId, String body) throws Exception {
    String json =
        mvc.perform(
                post("/trips/{t}/items", trip)
                    .cookie(Sessions.login(mvc, kakaoUserId))
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return Long.parseLong(json.replaceAll(".*\"id\":(\\d+).*", "$1"));
  }
}
