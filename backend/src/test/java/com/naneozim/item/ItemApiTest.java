package com.naneozim.item;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 짐 추가 (api.md 짐, S5, NT15). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class ItemApiTest {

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
    kakaoHaram = 40_000 + trip * 10 + 1;
    kakaoMinji = kakaoHaram + 1;
    haram = fixtures.member(trip, fixtures.user(kakaoHaram), "하람", null);
    minji = fixtures.member(trip, fixtures.user(kakaoMinji), "민지", null);
  }

  @Test
  void 개인_짐을_추가하면_부른_사람의_비공개_짐이고_품목의_예상_무게가_들어간다() throws Exception {
    create(kakaoHaram, "{\"category\":\"PERSONAL\",\"name\":\" 보조 배터리 \"}")
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.category").value("PERSONAL"))
        .andExpect(jsonPath("$.name").value("보조 배터리"))
        .andExpect(jsonPath("$.quantity").value(1))
        .andExpect(jsonPath("$.weightG").value(200))
        .andExpect(jsonPath("$.weightEstimated").value(true))
        .andExpect(jsonPath("$.location").value("CHECKED"))
        .andExpect(jsonPath("$.visible").value(false))
        .andExpect(jsonPath("$.checked").value(false))
        .andExpect(jsonPath("$.needsPurchase").isEmpty());
    assertThat(owner("보조 배터리")).isEqualTo(haram);
  }

  @Test
  @DisplayName("NT15 방장이 아닌 민지가 공용 짐을 추가하면 방에 하나 생긴다")
  void 공용_짐_추가() throws Exception {
    create(
            kakaoMinji,
            "{\"category\":\"SHARED\",\"name\":\"멀티탭\",\"needsPurchase\":true,\"weightG\":0,"
                + "\"assigneeMemberId\":"
                + haram
                + "}")
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.category").value("SHARED"))
        .andExpect(jsonPath("$.weightG").value(0))
        .andExpect(jsonPath("$.weightEstimated").value(false))
        .andExpect(jsonPath("$.needsPurchase").value(true))
        .andExpect(jsonPath("$.assigneeMemberId").value(haram))
        .andExpect(jsonPath("$.visible").isEmpty());
  }

  @Test
  void 이름이_공백뿐이거나_20자를_넘거나_수량이_0이면_400이다() throws Exception {
    for (String body :
        new String[] {
          "{\"category\":\"PERSONAL\",\"name\":\"   \"}",
          "{\"category\":\"PERSONAL\",\"name\":\"" + "가".repeat(21) + "\"}",
          "{\"category\":\"PERSONAL\",\"name\":\"양말\",\"quantity\":0}",
          "{\"category\":\"PERSONAL\",\"name\":\"양말\",\"weightG\":-1}",
          "{\"name\":\"양말\"}",
          "{\"category\":\"SHARED\",\"name\":\"멀티탭\",\"location\":\"ON_BODY\"}",
          "{\"category\":\"SHARED\",\"name\":\"멀티탭\",\"assigneeMemberId\":999999}"
        }) {
      create(kakaoHaram, body)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
          .andExpect(jsonPath("$.message").value("입력한 내용을 다시 확인해 주세요."));
    }
  }

  @Test
  void 공용_짐을_비공개로_하거나_다른_짐에_담당이나_구매를_넣으면_400이다() throws Exception {
    create(kakaoHaram, "{\"category\":\"SHARED\",\"name\":\"멀티탭\",\"visible\":false}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("공용 짐은 늘 공개돼요."));
    create(kakaoHaram, "{\"category\":\"PERSONAL\",\"name\":\"양말\",\"needsPurchase\":true}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("공용 짐에서만 할 수 있어요."));
    create(
            kakaoHaram,
            "{\"category\":\"REQUIRED\",\"name\":\"여권\",\"assigneeMemberId\":" + minji + "}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("공용 짐에서만 할 수 있어요."));
  }

  @Test
  void 로그인하지_않으면_401_멤버가_아니면_404다() throws Exception {
    mvc.perform(
            post("/trips/{t}/items", trip)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"category\":\"PERSONAL\",\"name\":\"양말\"}"))
        .andExpect(status().isUnauthorized());
    long stranger = 40_000 + trip * 10 + 9;
    new TripFixtures(jdbc).user(stranger);

    create(stranger, "{\"category\":\"PERSONAL\",\"name\":\"양말\"}")
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
  }

  private ResultActions create(long kakaoUserId, String body) throws Exception {
    return mvc.perform(
        post("/trips/{t}/items", trip)
            .cookie(login(kakaoUserId))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private Cookie login(long kakaoUserId) throws Exception {
    return Sessions.login(mvc, kakaoUserId);
  }

  private long owner(String name) {
    return jdbc.queryForObject(
        "select owner_member_id from item where trip_id = ? and name = ?", Long.class, trip, name);
  }
}
