package com.naneozim.item;

import static com.naneozim.support.TripFixtures.publicId;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@IntegrationTest
class RecommendationFlowTest {
  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  private Cookie session;
  private long user;

  @Test
  void 마지막_행만_집계에_영향을_주고_노출_뒤에는_재등록해도_추천하지_않는다() throws Exception {
    String first = room("REAL");
    long old = add(first, "여행소품", 1);
    long duplicate = add(first, "여행 소품", 2);
    String second = room("REAL");
    add(second, "여행소품", 1);
    String demo = room("DEMO");
    add(demo, "여행소품", 1);
    String auto = room("REAL");
    long automatic = add(auto, "여행소품", 1);
    jdbc.update("update item set registration_source='DEFAULT_AUTO' where id=?", automatic);
    decide(second, "").andExpect(jsonPath("$.items").isEmpty());

    String third = room("REAL");
    long latest = add(third, "여행소품", 4);
    decide(demo, "").andExpect(jsonPath("$.items").isEmpty());
    mvc.perform(
            patch(first + "/items/" + old)
                .cookie(session)
                .with(csrf())
                .contentType("application/json")
                .content("{\"version\":0,\"quantity\":9}"))
        .andExpect(status().isOk());
    remove(first, duplicate);
    mvc.perform(get(third + "/me/item-recommendations").cookie(session))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].itemId").value(latest))
        .andExpect(jsonPath("$.items[0].quantity").value(4))
        .andExpect(jsonPath("$.items[0].tripCount").value(3));

    remove(third, latest);
    decide(second, "").andExpect(jsonPath("$.items").isEmpty());
    long restored = add(third, "여행소품", 3);
    decide(third, "").andExpect(jsonPath("$.items[0].itemId").value(restored));
    remove(third, restored);
    add(third, "여행소품", 5);
    decide(third, "").andExpect(jsonPath("$.items").isEmpty());
  }

  @Test
  void 여러_후보를_저장_제외_보류하면_다음_여행에는_보류한_짐만_다시_추천한다() throws Exception {
    for (int i = 0; i < 2; i++) {
      String trip = room("REAL");
      add(trip, "소품가", 1);
      add(trip, "소품나", 1);
      add(trip, "소품다", 1);
    }
    String third = room("REAL");
    long save = add(third, "소품가", 2);
    long exclude = add(third, "소품나", 1);
    long later = add(third, "소품다", 1);
    decide(third, "").andExpect(jsonPath("$.items.length()").value(3));
    decide(
        third,
        """
        {"itemId":%d,"action":"SAVE"},{"itemId":%d,"action":"EXCLUDE"},
        {"itemId":%d,"action":"LATER"}
        """
            .formatted(save, exclude, later));
    decide(third, "").andExpect(jsonPath("$.items").isEmpty());
    mvc.perform(get("/me/favorite-items").cookie(session))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].name").value("소품가"))
        .andExpect(jsonPath("$.items[0].quantity").value(2));

    String fourth = room("REAL");
    add(fourth, "소품가", 1);
    add(fourth, "소품나", 1);
    add(fourth, "소품다", 1);
    decide(fourth, "")
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].name").value("소품다"))
        .andExpect(jsonPath("$.items[0].tripCount").value(4));
  }

  private String room(String kind) throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    long trip = fixtures.trip();
    jdbc.update("update trip set beta_cohort=? where id=?", kind, trip);
    if (session == null) {
      long kakao = 447000000L + trip;
      user = fixtures.user(kakao);
      session = Sessions.login(mvc, kakao);
    }
    fixtures.member(trip, user, "하람", null);
    return "/trips/" + publicId(trip);
  }

  private long add(String trip, String name, int quantity) throws Exception {
    String body =
        """
        {"category":"PERSONAL","name":"%s","quantity":%d}
        """
            .formatted(name, quantity);
    String response =
        mvc.perform(
                post(trip + "/items")
                    .cookie(session)
                    .with(csrf())
                    .contentType("application/json")
                    .content(body))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return JsonPath.<Number>read(response, "$.id").longValue();
  }

  private void remove(String trip, long id) throws Exception {
    mvc.perform(delete(trip + "/items/" + id).cookie(session).with(csrf()))
        .andExpect(status().isNoContent());
  }

  private ResultActions decide(String trip, String rows) throws Exception {
    return mvc.perform(
            post(trip + "/me/item-recommendations")
                .cookie(session)
                .with(csrf())
                .contentType("application/json")
                .content("{\"rows\":[" + rows + "]}"))
        .andExpect(status().isOk());
  }
}
