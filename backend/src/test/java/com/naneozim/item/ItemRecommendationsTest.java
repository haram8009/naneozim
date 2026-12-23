package com.naneozim.item;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.naneozim.support.*;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@IntegrationTest
class ItemRecommendationsTest {
  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  Cookie session;
  String url;
  long user, trip;

  long add(int quantity) throws Exception {
    mvc.perform(
            post("/trips/{t}/items", publicId(trip))
                .cookie(session)
                .with(csrf())
                .contentType("application/json")
                .content(
                    "{\"category\":\"PERSONAL\",\"name\":\"내 소품\",\"quantity\":" + quantity + "}"))
        .andExpect(status().isCreated());
    return jdbc.queryForObject("select max(id) from item where trip_id=?", Long.class, trip);
  }

  void room(String kind) throws Exception {
    TripFixtures f = new TripFixtures(jdbc);
    trip = f.trip();
    jdbc.update("update trip set beta_cohort=? where id=?", kind, trip);
    if (session == null) {
      long kakao = 990000000L + trip;
      user = f.user(kakao);
      session = Sessions.login(mvc, kakao);
    }
    f.member(trip, user, "하람", null);
    url = "/trips/" + publicId(trip) + "/me/item-recommendations";
    add(1);
  }

  ResultActions act(String rows) throws Exception {
    return mvc.perform(
        post(url)
            .cookie(session)
            .with(csrf())
            .contentType("application/json")
            .content("{\"rows\":[" + rows + "]}"));
  }

  @Test
  void 인증과_후보_입력을_검사한다() throws Exception {
    room("REAL");
    mvc.perform(get(url)).andExpect(status().isUnauthorized());
    mvc.perform(post(url).with(csrf())).andExpect(status().isUnauthorized());
    act("null").andExpect(status().isBadRequest());
    act("{\"itemId\":1,\"action\":\"SAVE\"}").andExpect(status().isBadRequest());
  }

  @Test
  void 실제_세_여행에서만_한번_제안하고_최근_한_행을_저장한다() throws Exception {
    room("REAL");
    add(2);
    room("REAL");
    room("DEMO");
    act("").andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
    room("REAL");
    long id = add(4);
    mvc.perform(get(url).cookie(session))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].tripCount").value(3))
        .andExpect(jsonPath("$.items[0].quantity").value(4));
    Callable<String> show =
        () -> act("").andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    assertThat(Concurrent.atOnce(List.of(show, show)))
        .filteredOn(body -> body.contains("itemId"))
        .hasSize(1);
    String save = "{\"itemId\":" + id + ",\"action\":\"SAVE\"}";
    act(save).andExpect(status().isOk());
    assertThat(
            jdbc.queryForObject(
                "select quantity from favorite_item where user_id=?", Integer.class, user))
        .isEqualTo(4);
    room("REAL");
    act("").andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
  }

  @Test
  void 추천에서_저장한_짐은_목록에_보이고_직접_저장한_짐은_추천하지_않는다() throws Exception {
    room("REAL");
    room("REAL");
    room("REAL");
    long id = add(4);
    jdbc.update("update item set conditions='{\"batteryWh\":37}' where id=?", id);
    act("").andExpect(jsonPath("$.items.length()").value(1));
    act("{\"itemId\":" + id + ",\"action\":\"SAVE\"}").andExpect(status().isOk());
    mvc.perform(get("/me/favorite-items").cookie(session))
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].quantity").value(4))
        .andExpect(jsonPath("$.items[0].conditions.batteryWh").value(37))
        .andExpect(jsonPath("$.items[0].version").value(0));
    favorite().andExpect(jsonPath("$.rows[0].result").value("ALREADY_SAVED"));

    session = null;
    room("REAL");
    room("REAL");
    room("REAL");
    favorite().andExpect(jsonPath("$.rows[0].result").value("CREATED"));
    act("").andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
  }

  @Test
  void 특수_공백이_있는_짐도_저장하거나_제외하면_추천하지_않는다() throws Exception {
    for (int i = 0; i < 3; i++) {
      room("REAL");
      jdbc.update("update item set name=? where trip_id=?", "내\u00a0소품", trip);
    }
    mvc.perform(get(url).cookie(session)).andExpect(jsonPath("$.items.length()").value(1));
    favorite().andExpect(jsonPath("$.rows[0].result").value("CREATED"));
    act("").andExpect(jsonPath("$.items").isEmpty());
    jdbc.update("delete from favorite_item where user_id=?", user);
    jdbc.update(
        "insert into recommendation_exclusion(user_id,identity_key,name) values(?,'n:내소품','내 소품')",
        user);
    act("").andExpect(jsonPath("$.items").isEmpty());
  }

  private ResultActions favorite() throws Exception {
    return mvc.perform(
        post("/me/favorite-items")
            .cookie(session)
            .with(csrf())
            .contentType("application/json")
            .content("{\"rows\":[{\"clientRowId\":\"a\",\"name\":\"내 소품\"}]}"));
  }
}
