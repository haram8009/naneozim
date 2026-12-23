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
import com.naneozim.support.ReviewedCarriage;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

// 내 가방 칸: 무게 합계, 확정을 막는 것, 경고 (api.md 수하물·확정·반입 검사 GET /me/items 덧붙임, S19). 모든 응답은 계약 검사가
// openapi.yaml과 대조한다
@IntegrationTest
class MyBagApiTest {

  // 이 작업의 카카오 ID 범위(1_400_000_000~) 중 이 클래스 몫
  private static final AtomicLong KAKAO = new AtomicLong(1_400_300_000L);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  long trip;
  long haramId;
  Cookie haram;

  @BeforeEach
  void setUp() throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    long kakao = KAKAO.incrementAndGet();
    haramId = fixtures.member(trip, fixtures.user(kakao), "하람", null);
    haram = Sessions.login(mvc, kakao);
  }

  @Test
  @ReviewedCarriage
  @DisplayName("NT20 300g × 2개(위탁), 200g(기내), 100g(몸)이면 위탁 600g, 기내 200g")
  void 몸에_지닌_짐은_합계에서_뺀다() throws Exception {
    baggage("{\"noFlight\":false,\"cabinAllowanceG\":7000,\"checkedAllowanceG\":15000}");
    item("하의", 2, 300, "CHECKED");
    item("책", 1, 200, "CABIN");
    item("지갑", 1, 100, "ON_BODY");

    myItems()
        .andExpect(jsonPath("$.bag.checkedTotalG").value(600))
        .andExpect(jsonPath("$.bag.cabinTotalG").value(200))
        .andExpect(jsonPath("$.bag.checkedOverG").value(0))
        .andExpect(jsonPath("$.confirmBlockers").isEmpty())
        .andExpect(jsonPath("$.confirmWarnings").isEmpty());
  }

  @Test
  @DisplayName("NT22 지금 위치의 판정이 금지·확인 필요인 짐은 경고다")
  void 반입_판정이_경고가_된다() throws Exception {
    baggage("{\"noFlight\":false,\"cabinAllowanceG\":7000,\"checkedAllowanceG\":15000}");
    long battery = item("보조배터리", 1, 200, "CHECKED");
    long shampoo = item("샴푸", 1, 300, "CABIN");

    myItems()
        .andExpect(jsonPath("$.confirmBlockers").isEmpty())
        .andExpect(
            jsonPath("$.confirmWarnings[*].type")
                .value(Matchers.contains("CARRIAGE_FORBIDDEN", "CARRIAGE_NEEDS_REVIEW")))
        .andExpect(
            jsonPath("$.confirmWarnings[*].itemId")
                .value(Matchers.contains((int) battery, (int) shampoo)));
  }

  @Test
  @ReviewedCarriage
  @DisplayName("NT58·NT66 위탁 0.8kg, 기내 0.5kg 초과를 보여주고 경고는 하나다")
  void 무게가_넘으면_넘은_만큼_보여준다() throws Exception {
    baggage("{\"noFlight\":false,\"cabinAllowanceG\":7000,\"checkedAllowanceG\":3000}");
    item("하의", 1, 3800, "CHECKED");
    item("책", 1, 7500, "CABIN");

    myItems()
        .andExpect(jsonPath("$.bag.checkedOverG").value(800))
        .andExpect(jsonPath("$.bag.cabinOverG").value(500))
        .andExpect(jsonPath("$.confirmWarnings.length()").value(1))
        .andExpect(jsonPath("$.confirmWarnings[0].type").value("OVERWEIGHT"))
        .andExpect(jsonPath("$.confirmWarnings[0].itemId").isEmpty());
  }

  @Test
  @DisplayName("NT65 가방 무게는 위탁 합계에, 위탁 허용량이 0kg이면 기내 합계에 더한다")
  void 가방_무게를_합계에_더한다() throws Exception {
    baggage(
        "{\"noFlight\":false,\"cabinAllowanceG\":7000,\"checkedAllowanceG\":5000,\"bagWeightG\":2000}");
    item("하의", 1, 3800, "CHECKED");
    myItems()
        .andExpect(jsonPath("$.bag.checkedTotalG").value(5800))
        .andExpect(jsonPath("$.bag.checkedOverG").value(800))
        .andExpect(jsonPath("$.bag.cabinTotalG").value(0));

    baggage(
        "{\"noFlight\":false,\"cabinAllowanceG\":7000,\"checkedAllowanceG\":0,\"bagWeightG\":2000}");
    myItems()
        .andExpect(jsonPath("$.bag.cabinTotalG").value(2000))
        .andExpect(jsonPath("$.bag.checkedTotalG").value(3800))
        .andExpect(jsonPath("$.bag.checkedOverG").value(3800));
  }

  @Test
  @DisplayName("NT78 홈과 다른 멤버의 짐 응답에는 무게 합계·초과·확정 검사가 없다")
  void 다른_멤버에게는_가방_칸이_없다() throws Exception {
    baggage("{\"noFlight\":false,\"cabinAllowanceG\":7000,\"checkedAllowanceG\":3000}");
    item("보조배터리", 1, 3800, "CHECKED");
    long kakao = KAKAO.incrementAndGet();
    TripFixtures fixtures = new TripFixtures(jdbc);
    fixtures.member(trip, fixtures.user(kakao), "민지", null);
    Cookie minji = Sessions.login(mvc, kakao);

    for (String url :
        List.of(
            "/trips/" + publicId(trip),
            "/trips/" + publicId(trip) + "/members/" + haramId + "/items")) {
      String body =
          mvc.perform(get(url).cookie(minji))
              .andExpect(status().isOk())
              .andReturn()
              .getResponse()
              .getContentAsString();
      assertThat(body)
          .doesNotContain(
              "cabinTotalG",
              "checkedTotalG",
              "cabinOverG",
              "checkedOverG",
              "bagWeightG",
              "OVERWEIGHT",
              "confirmBlockers",
              "sourceUrl");
    }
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

  private long item(String name, int quantity, int weightG, String location) throws Exception {
    String json =
        "{\"category\":\"PERSONAL\",\"name\":\"%s\",\"quantity\":%d,\"weightG\":%d,\"location\":\"%s\"}"
            .formatted(name, quantity, weightG, location);
    MvcResult result =
        mvc.perform(
                post("/trips/{t}/items", publicId(trip))
                    .cookie(haram)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(json))
            .andExpect(status().isCreated())
            .andReturn();
    return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
  }

  private ResultActions myItems() throws Exception {
    return mvc.perform(get("/trips/{t}/me/items", publicId(trip)).cookie(haram))
        .andExpect(status().isOk());
  }
}
