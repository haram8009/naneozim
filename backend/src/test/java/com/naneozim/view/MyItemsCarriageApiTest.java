package com.naneozim.view;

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
import com.naneozim.support.ReviewedCarriage;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 내 짐의 반입 판정과 허용량 (api.md 수하물·확정·반입 검사 GET /me/items 덧붙임, S10). 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class MyItemsCarriageApiTest {

  // 이 작업의 카카오 ID 범위(1_400_000_000~). 미리보기 테스트와 겹치지 않게 뒤쪽을 쓴다
  private static final AtomicLong KAKAO = new AtomicLong(1_400_100_000L);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  long trip;
  long haramId;
  Cookie haram;
  Cookie minji;

  @BeforeEach
  void setUp() throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    long kakaoHaram = KAKAO.incrementAndGet();
    long kakaoMinji = KAKAO.incrementAndGet();
    haramId = fixtures.member(trip, fixtures.user(kakaoHaram), "하람", null);
    fixtures.member(trip, fixtures.user(kakaoMinji), "민지", null);
    haram = Sessions.login(mvc, kakaoHaram);
    minji = Sessions.login(mvc, kakaoMinji);
  }

  @Test
  @ReviewedCarriage
  @DisplayName("NT26 짐마다 세 위치의 판정을 준다: 보조배터리 위탁, 기내 공구, 샴푸, 규칙 없는 짐")
  void 짐마다_세_위치의_판정을_준다() throws Exception {
    long battery = create("PERSONAL", "보조배터리", 1, "CHECKED");
    long tool = create("PERSONAL", "공구", 1, "CABIN");
    long shampoo = create("REQUIRED", "샴푸", 1, "CABIN");
    long unknown = create("PERSONAL", "요가매트", 1, "CHECKED");

    myItems()
        .andExpect(jsonPath("$.baggage").isEmpty())
        .andExpect(jsonPath(at(battery) + ".carriage.CHECKED.result").value("FORBIDDEN"))
        .andExpect(jsonPath(at(battery) + ".carriage.CHECKED.effectiveDate").value("2026-12-12"))
        .andExpect(jsonPath(at(tool) + ".carriage.CABIN.result").value("LIMITED"))
        .andExpect(jsonPath(at(shampoo) + ".carriage.CABIN.result").value("NEEDS_REVIEW"))
        .andExpect(jsonPath(at(unknown) + ".carriage.CHECKED.result").value("NEEDS_REVIEW"));
  }

  @Test
  @DisplayName("NT29 개인 짐과 공용 짐의 별칭이 다른 보조배터리도 수량을 합친다")
  void 분류가_달라도_같은_품목의_수량을_합친다() throws Exception {
    long mine = create("PERSONAL", "보조배터리", 2, "CABIN");
    long assigned =
        create(
            "{\"category\":\"SHARED\",\"name\":\"배터리팩\",\"assigneeMemberId\":%d}"
                .formatted(haramId));

    myItems()
        .andExpect(jsonPath(at(mine) + ".carriage.CABIN.result").value("FORBIDDEN"))
        .andExpect(
            jsonPath(at(mine) + ".carriage.CHECKED.reasons[0].code").value("INVALID_LOCATION"))
        .andExpect(jsonPath(at(mine) + ".carriage.CHECKED.reasons[1].totalQuantity").value(3))
        .andExpect(jsonPath(at(assigned) + ".carriage.CABIN.result").value("FORBIDDEN"));
  }

  @Test
  @DisplayName("NT18·NT78 다른 멤버의 비공개 짐은 내 수량 초과 사유에 포함하지 않는다")
  void 내_반입_사유에는_내가_운반하는_수량만_표시한다() throws Exception {
    long mine = create("PERSONAL", "보조배터리", 3, "CABIN");
    mvc.perform(
            post("/trips/{t}/items", publicId(trip))
                .cookie(minji)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"category":"PERSONAL","name":"배터리팩","quantity":4,"location":"CABIN","visible":false}
                    """))
        .andExpect(status().isCreated());

    myItems().andExpect(jsonPath(at(mine) + ".carriage.CABIN.reasons[0].totalQuantity").value(3));
    mvc.perform(
            get("/trips/{t}/me/carriage-preview", publicId(trip))
                .cookie(haram)
                .param("name", "보조배터리")
                .param("quantity", "1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.carriage.CABIN.reasons[0].totalQuantity").value(4));
  }

  @Test
  void 항공편_없음이면_판정이_없고_허용량을_준다() throws Exception {
    create("PERSONAL", "보조배터리", 1, "CHECKED");
    mvc.perform(
            put("/trips/{t}/me/baggage", publicId(trip))
                .cookie(haram)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"noFlight\":true,\"bagWeightG\":1500}"))
        .andExpect(status().isOk());

    myItems()
        .andExpect(jsonPath("$.baggage.noFlight").value(true))
        .andExpect(jsonPath("$.baggage.bagWeightG").value(1500))
        .andExpect(jsonPath("$.items[0].carriage").isEmpty());
  }

  @Test
  @DisplayName("NT78 다른 멤버의 짐 응답에는 반입 판정이 없다")
  void 다른_멤버에게는_반입_판정이_없다() throws Exception {
    create("PERSONAL", "보조배터리", 1, "CHECKED");

    String body =
        mvc.perform(get("/trips/{t}/members/{m}/items", publicId(trip), haramId).cookie(minji))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(body).doesNotContain("carriage", "sourceUrl", "FORBIDDEN", "보조배터리");
  }

  private long create(String category, String name, int quantity, String location)
      throws Exception {
    return create(
        "{\"category\":\"%s\",\"name\":\"%s\",\"quantity\":%d,\"location\":\"%s\"}"
            .formatted(category, name, quantity, location));
  }

  private long create(String json) throws Exception {
    String response =
        mvc.perform(
                post("/trips/{t}/items", publicId(trip))
                    .cookie(haram)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(json))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return ((Number) JsonPath.read(response, "$.id")).longValue();
  }

  private ResultActions myItems() throws Exception {
    return mvc.perform(get("/trips/{t}/me/items", publicId(trip)).cookie(haram))
        .andExpect(status().isOk());
  }

  /** 내 짐 응답에서 그 짐의 MyItem. */
  private static String at(long itemId) {
    return "$.items[?(@.item.id == " + itemId + ")]";
  }
}
