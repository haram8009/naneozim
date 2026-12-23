package com.naneozim.item;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 사전에 없는 이름의 예상 무게(S24 자동 분석)를 저장한다 (api.md 짐, #535)
@IntegrationTest
class ItemWeightEstimatedApiTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  long trip;
  long kakao;
  long kakaoMinji;
  long haram;
  long minji;

  @BeforeEach
  void setUp() {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    kakao = 5_350_000 + trip * 10 + 1;
    kakaoMinji = kakao + 1;
    haram = fixtures.member(trip, fixtures.user(kakao), "하람", null);
    minji = fixtures.member(trip, fixtures.user(kakaoMinji), "민지", null);
  }

  @ParameterizedTest
  @ValueSource(strings = {"PERSONAL", "SHARED", "REQUIRED"})
  void 예상_무게로_추가한_짐은_이름을_바꾸면_새_품목의_무게를_따른다(String category) throws Exception {
    long id = estimated(category);

    update(id, "{\"version\":0,\"name\":\"카메라\"}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.weightG").value(500))
        .andExpect(jsonPath("$.weightEstimated").value(true));
    update(id, "{\"version\":1,\"name\":\"가족사진\"}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.weightG").isEmpty())
        .andExpect(jsonPath("$.weightEstimated").value(false));
  }

  @ParameterizedTest
  @ValueSource(strings = {"PERSONAL", "SHARED", "REQUIRED"})
  void 이름과_예상_무게를_함께_고치면_보낸_무게가_예상으로_남는다(String category) throws Exception {
    long id = create("{\"category\":\"" + category + "\",\"name\":\"카메라\",\"weightG\":7}");

    update(id, "{\"version\":0,\"name\":\"가상짐\",\"weightG\":300,\"weightEstimated\":true}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.weightG").value(300))
        .andExpect(jsonPath("$.weightEstimated").value(true));
  }

  @Test
  void 같은_무게라도_예상_표시_없이_보내면_직접_넣은_무게가_된다() throws Exception {
    long id = estimated("PERSONAL");

    update(id, "{\"version\":0,\"quantity\":2,\"weightEstimated\":false}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.weightEstimated").value(true));
    update(id, "{\"version\":1,\"weightG\":187}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.weightG").value(187))
        .andExpect(jsonPath("$.weightEstimated").value(false));
    update(id, "{\"version\":2,\"weightG\":187,\"weightEstimated\":false}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.weightEstimated").value(false));
  }

  @Test
  void 무게_없이_예상이라고_보내면_400이고_짐은_그대로다() throws Exception {
    add("{\"category\":\"PERSONAL\",\"name\":\"가상짐\",\"weightEstimated\":true}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    long id = create("{\"category\":\"PERSONAL\",\"name\":\"부적\",\"weightG\":7}");
    update(id, "{\"version\":0,\"quantity\":3,\"weightEstimated\":true}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    update(id, "{\"version\":0,\"name\":\"부적\"}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.quantity").value(1))
        .andExpect(jsonPath("$.weightEstimated").value(false));
  }

  @Test
  @DisplayName("NT15 필수 짐의 예상 무게는 내 값에만 저장되고 다른 멤버가 직접 넣은 무게는 남는다")
  void 필수_짐의_예상_무게는_내_값만_바꾼다() throws Exception {
    long id = create("{\"category\":\"REQUIRED\",\"name\":\"가상짐\"}");
    update(kakaoMinji, id, "{\"version\":0,\"weightG\":45}").andExpect(status().isOk());

    update(id, "{\"version\":0,\"weightG\":187,\"weightEstimated\":true}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(0));
    assertThat(weights(id)).containsExactly(haram + " 187 true", minji + " 45 false");

    update(kakaoMinji, id, "{\"version\":0,\"name\":\"카메라\"}").andExpect(status().isOk());
    assertThat(weights(id)).containsExactly(haram + " 500 true", minji + " 45 false");
  }

  private List<String> weights(long id) {
    return jdbc.query(
        "select member_id, weight_g, weight_estimated from required_item_state where item_id = ? order by member_id",
        (rs, i) -> rs.getLong(1) + " " + rs.getInt(2) + " " + rs.getBoolean(3),
        id);
  }

  private long estimated(String category) throws Exception {
    return id(
        add("{\"category\":\""
                + category
                + "\",\"name\":\"가상짐\",\"weightG\":187,\"weightEstimated\":true}")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.weightG").value(187))
            .andExpect(jsonPath("$.weightEstimated").value(true)));
  }

  private long create(String body) throws Exception {
    return id(add(body).andExpect(status().isCreated()));
  }

  private static long id(ResultActions result) throws Exception {
    Number id = JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
    return id.longValue();
  }

  private ResultActions add(String body) throws Exception {
    return mvc.perform(
        post("/trips/{t}/items", publicId(trip))
            .cookie(Sessions.login(mvc, kakao))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private ResultActions update(long id, String body) throws Exception {
    return update(kakao, id, body);
  }

  private ResultActions update(long user, long id, String body) throws Exception {
    return mvc.perform(
        patch("/trips/{t}/items/{id}", publicId(trip), id)
            .cookie(Sessions.login(mvc, user))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }
}
