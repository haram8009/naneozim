package com.naneozim.item;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 이름 확인에서 고른 품목의 저장 (AI·N N05, log 12/22, openapi
// CreateItemRequest·UpdateItemRequest.catalogItemId)
@IntegrationTest
class ItemCatalogChoiceApiTest {

  static final String CHOSEN = "naneozim.ai.catalog.chosen";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired MeterRegistry meters;

  long trip;
  long haram;
  long minji;
  long kakaoHaram;
  long kakaoMinji;
  long powerBank;

  @BeforeEach
  void setUp() {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    kakaoHaram = 70_000 + trip * 10 + 1;
    kakaoMinji = kakaoHaram + 1;
    haram = fixtures.member(trip, fixtures.user(kakaoHaram), "하람", null);
    minji = fixtures.member(trip, fixtures.user(kakaoMinji), "민지", null);
    powerBank = catalogId("보조배터리");
  }

  @Test
  void 고른_품목으로_추가하면_이름은_그대로고_품목과_예상_무게는_고른_품목을_따른다() throws Exception {
    double before = chosen("create");

    create(
            kakaoHaram,
            "{\"category\":\"PERSONAL\",\"name\":\"배터리\",\"catalogItemId\":" + powerBank + "}")
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.name").value("배터리"))
        .andExpect(jsonPath("$.weightG").value(200))
        .andExpect(jsonPath("$.weightEstimated").value(true))
        // 고른 품목이 위험 품목이라 위치를 비워 두고 직접 고르게 한다(S10)
        .andExpect(jsonPath("$.location").isEmpty());

    assertThat(
            jdbc.queryForObject(
                "select catalog_item_id from item where trip_id = ? and name = '배터리'",
                Long.class,
                trip))
        .isEqualTo(powerBank);
    assertThat(chosen("create")).isEqualTo(before + 1);
  }

  @Test
  void 고른_품목을_보내지_않으면_이름으로_찾고_선택으로_세지_않는다() throws Exception {
    double before = chosen("create");

    long id = createdId(kakaoHaram, "{\"category\":\"PERSONAL\",\"name\":\"배터리\"}");

    assertThat(itemRow(id)).isEqualTo("배터리 null");
    assertThat(chosen("create")).isEqualTo(before);
  }

  @Test
  void 품목_사전에_없는_catalogItemId로_추가하면_400이고_세지_않는다() throws Exception {
    double before = chosen("create");

    create(kakaoHaram, "{\"category\":\"PERSONAL\",\"name\":\"배터리\",\"catalogItemId\":987654321}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));

    assertThat(
            jdbc.queryForObject("select count(*) from item where trip_id = ?", Integer.class, trip))
        .isZero();
    assertThat(chosen("create")).isEqualTo(before);
  }

  private long catalogId(String name) {
    return jdbc.queryForObject("select id from catalog_item where name = ?", Long.class, name);
  }

  private String itemRow(long id) {
    return jdbc.queryForObject(
        "select concat(name, ' ', coalesce(catalog_item_id::text, 'null')) from item where id = ?",
        String.class,
        id);
  }

  private double chosen(String action) {
    return meters.counter(CHOSEN, "action", action).count();
  }

  private ResultActions create(long kakaoUserId, String body) throws Exception {
    return mvc.perform(
        post("/trips/{t}/items", publicId(trip))
            .cookie(Sessions.login(mvc, kakaoUserId))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private long createdId(long kakaoUserId, String body) throws Exception {
    String json =
        create(kakaoUserId, body)
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return Long.parseLong(json.replaceAll("(?s).*\"id\":(\\d+).*", "$1"));
  }
}
