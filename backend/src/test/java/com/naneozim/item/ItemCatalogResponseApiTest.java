package com.naneozim.item;

import static com.naneozim.support.TripFixtures.publicId;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 짐 응답의 품목 (AI·N N05, log 12/22 '고른 품목으로 저장한 짐의 수정', openapi ItemResponse.catalogItem).
// 모든 응답은 계약 검사가 명세와 대조한다.
@IntegrationTest
class ItemCatalogResponseApiTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  long trip;
  long kakaoHaram;
  long kakaoMinji;
  long powerBank;

  @BeforeEach
  void setUp() {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    kakaoHaram = 80_000 + trip * 10 + 1;
    kakaoMinji = kakaoHaram + 1;
    fixtures.member(trip, fixtures.user(kakaoHaram), "하람", null);
    fixtures.member(trip, fixtures.user(kakaoMinji), "민지", null);
    powerBank = jdbc.queryForObject("select id from catalog_item where name = '보조배터리'", Long.class);
  }

  @Test
  void 고른_품목으로_추가하면_응답에_그_품목과_표준명이_있다() throws Exception {
    create("{\"category\":\"PERSONAL\",\"name\":\"배터리\",\"catalogItemId\":" + powerBank + "}")
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.name").value("배터리"))
        .andExpect(jsonPath("$.catalogItem.catalogItemId").value(powerBank))
        .andExpect(jsonPath("$.catalogItem.name").value("보조배터리"));
  }

  @Test
  void 이름과_맞는_품목이_있으면_그_품목이고_없으면_null이다() throws Exception {
    create("{\"category\":\"SHARED\",\"name\":\"보조배터리\"}")
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.catalogItem.catalogItemId").value(powerBank))
        .andExpect(jsonPath("$.catalogItem.name").value("보조배터리"));
    create("{\"category\":\"REQUIRED\",\"name\":\"부적\"}")
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.catalogItem").isEmpty());
  }

  @Test
  void 고쳐서_품목이_바뀌면_응답의_품목도_바로_바뀐다() throws Exception {
    long id = createdId("{\"category\":\"PERSONAL\",\"name\":\"배터리\"}");

    update(id, "{\"version\":0,\"catalogItemId\":" + powerBank + "}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.catalogItem.catalogItemId").value(powerBank))
        .andExpect(jsonPath("$.catalogItem.name").value("보조배터리"));
    update(id, "{\"version\":1,\"name\":\"부적\"}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.catalogItem").isEmpty());
  }

  @Test
  void 내_짐과_다른_멤버가_보는_공용_짐에도_품목이_있다() throws Exception {
    create("{\"category\":\"PERSONAL\",\"name\":\"배터리\",\"catalogItemId\":" + powerBank + "}")
        .andExpect(status().isCreated());
    create("{\"category\":\"SHARED\",\"name\":\"보조배터리\"}").andExpect(status().isCreated());

    mvc.perform(get("/trips/{t}/me/items", publicId(trip)).cookie(Sessions.login(mvc, kakaoHaram)))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$.items[?(@.item.name == '배터리')].item.catalogItem.name").value("보조배터리"));
    mvc.perform(get("/trips/{t}", publicId(trip)).cookie(Sessions.login(mvc, kakaoMinji)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.sharedItems[0].catalogItem.catalogItemId").value(powerBank));
  }

  @Test
  void 충돌의_latest에도_지금_품목이_있다() throws Exception {
    long id =
        createdId(
            "{\"category\":\"PERSONAL\",\"name\":\"배터리\",\"catalogItemId\":" + powerBank + "}");
    update(id, "{\"version\":0,\"quantity\":2}").andExpect(status().isOk());

    update(id, "{\"version\":0,\"quantity\":3}")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.latest.catalogItem.name").value("보조배터리"));
  }

  private ResultActions create(String body) throws Exception {
    return mvc.perform(
        post("/trips/{t}/items", publicId(trip))
            .cookie(Sessions.login(mvc, kakaoHaram))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private long createdId(String body) throws Exception {
    String json =
        create(body).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    return Long.parseLong(json.replaceAll("(?s).*\"id\":(\\d+).*", "$1"));
  }

  private ResultActions update(long id, String body) throws Exception {
    return mvc.perform(
        patch("/trips/{t}/items/{id}", publicId(trip), id)
            .cookie(Sessions.login(mvc, kakaoHaram))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }
}
