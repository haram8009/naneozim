package com.naneozim.carriage;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.hamcrest.Matchers;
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

// 위치를 꼭 골라야 하는 위험 품목과, 반입 규칙만 있는 품목의 구분 (R07 위치 필수 기준 통일, S10·S19)
@IntegrationTest
class RestrictedItemApiTest {

  // 이 작업의 카카오 ID 범위(1_400_000_000~) 중 이 클래스 몫
  private static final AtomicLong KAKAO = new AtomicLong(1_400_700_000L);

  private static final String FLIGHT =
      "{\"noFlight\":false,\"cabinAllowanceG\":7000,\"checkedAllowanceG\":%d}";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  long trip;
  Cookie haram;

  @BeforeEach
  void setUp() throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    jdbc.update("update trip set route = 'INTERNATIONAL' where id = ?", trip);
    long kakao = KAKAO.incrementAndGet();
    fixtures.member(trip, fixtures.user(kakao), "하람", null);
    haram = Sessions.login(mvc, kakao);
  }

  @Test
  void 위험_품목은_전과_같은_10개다() {
    assertThat(jdbc.queryForList("select name from catalog_item where restricted", String.class))
        .containsExactlyInAnyOrder(
            "보조배터리", "전자담배", "라이터", "부탄가스", "샴푸", "선크림", "손소독제", "공구", "가위", "칼");
  }

  @ParameterizedTest
  @ValueSource(strings = {"세면도구", "치약", "고데기"})
  void 규칙만_있는_품목도_기본_위탁에서_미정으로_바꾸면_확정을_막는다(String name) throws Exception {
    baggage(FLIGHT.formatted(15000));
    add(name).andExpect(jsonPath("$.location").value("CHECKED"));
    jdbc.update("update item set location = null where trip_id = ?", trip);

    myItems()
        .andExpect(
            jsonPath("$.confirmBlockers[*].type").value(Matchers.contains("LOCATION_REQUIRED")));
    preview(name).andExpect(jsonPath("$.restricted").value(false));
  }

  @Test
  void 위탁을_금지하는_규칙이_있는_품목은_모두_위험_품목이다() {
    assertThat(
            jdbc.queryForList(
                """
                select distinct c.name from catalog_item c
                join carriage_rule r on r.catalog_item_id = c.id
                where r.location = 'CHECKED' and r.verdict = 'FORBIDDEN' and not c.restricted
                """,
                String.class))
        .isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"보조배터리", "샴푸"})
  void 위험_품목은_국내선에서도_위치를_골라야_확정한다(String name) throws Exception {
    jdbc.update("update trip set route = 'DOMESTIC' where id = ?", trip);
    baggage(FLIGHT.formatted(15000));
    add(name).andExpect(jsonPath("$.location").isEmpty());

    myItems()
        .andExpect(
            jsonPath("$.confirmBlockers[*].type").value(Matchers.contains("LOCATION_REQUIRED")));
    preview(name).andExpect(jsonPath("$.restricted").value(true));
  }

  @Test
  void 허용량을_넣지_않아도_위치를_고르지_않은_위험_품목을_함께_알린다() throws Exception {
    add("보조배터리");
    myItems()
        .andExpect(
            jsonPath("$.confirmBlockers[*].type")
                .value(Matchers.contains("BAGGAGE_MISSING", "LOCATION_REQUIRED")));
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void 사전에_없는_짐도_탑승자만_위치를_지정한다(boolean noFlight) throws Exception {
    baggage(noFlight ? "{\"noFlight\":true}" : FLIGHT.formatted(15000));
    add("요가매트");
    jdbc.update("update item set location = null where trip_id = ?", trip);

    if (noFlight) myItems().andExpect(jsonPath("$.confirmBlockers").isEmpty());
    else myItems().andExpect(jsonPath("$.confirmBlockers[0].type").value("LOCATION_REQUIRED"));
  }

  @Test
  void 항공편이_없으면_위치를_묻지_않고_판정하지_않는다() throws Exception {
    baggage("{\"noFlight\":true}");
    add("보조배터리");
    myItems()
        .andExpect(jsonPath("$.confirmBlockers").isEmpty())
        .andExpect(jsonPath("$.confirmWarnings").isEmpty())
        .andExpect(jsonPath("$.items[0].carriage").isEmpty());
  }

  @Test
  @DisplayName("위탁 허용량이 0이면 기내로 들어간 국제선 액체류의 용량 누락을 막고, 미리보기와 확정이 같은 사유를 준다")
  void 위탁이_없으면_기내_액체류의_용량_누락을_막는다() throws Exception {
    baggage(FLIGHT.formatted(0));
    add("세면도구").andExpect(jsonPath("$.location").value("CABIN"));
    add("상의").andExpect(jsonPath("$.location").value("CABIN"));

    String mine =
        myItems()
            .andExpect(jsonPath("$.confirmWarnings").isEmpty())
            .andExpect(
                jsonPath("$.confirmBlockers[*].type").value(Matchers.contains("CARRIAGE_LIMITED")))
            .andReturn()
            .getResponse()
            .getContentAsString();
    String preview = preview("세면도구").andReturn().getResponse().getContentAsString();
    List<Object> listed = JsonPath.read(mine, "$.items[?(@.item.name == '세면도구')].carriage");
    assertThat(listed).containsExactly((Object) JsonPath.read(preview, "$.carriage"));
  }

  private ResultActions add(String name) throws Exception {
    return mvc.perform(
            post("/trips/{t}/items", publicId(trip))
                .cookie(haram)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"category\":\"PERSONAL\",\"name\":\"%s\"}".formatted(name)))
        .andExpect(status().isCreated());
  }

  private ResultActions myItems() throws Exception {
    return mvc.perform(get("/trips/{t}/me/items", publicId(trip)).cookie(haram))
        .andExpect(status().isOk());
  }

  private ResultActions preview(String name) throws Exception {
    return mvc.perform(
            get("/trips/{t}/me/carriage-preview", publicId(trip))
                .cookie(haram)
                .param("name", name)
                .param("quantity", "1"))
        .andExpect(status().isOk());
  }

  private void baggage(String json) throws Exception {
    mvc.perform(
            put("/trips/{t}/me/baggage", publicId(trip))
                .cookie(haram)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json))
        .andExpect(status().isOk());
  }
}
