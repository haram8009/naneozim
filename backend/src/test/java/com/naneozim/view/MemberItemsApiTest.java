package com.naneozim.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 다른 멤버의 짐 (api.md 짐, S17, NT17, NT18, NT37). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class MemberItemsApiTest {

  /** 비공개 짐의 표식 이름. 다른 멤버의 응답 어디에도 나오면 안 된다(NT18). */
  static final String SECRET = "비밀일기장XQ";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  TripFixtures fixtures;
  long trip;
  long junho;
  long minji;
  long kakaoJunho;
  long kakaoMinji;

  @BeforeEach
  void setUp() {
    fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    kakaoJunho = 60_000 + trip * 10 + 1;
    kakaoMinji = kakaoJunho + 1;
    junho = fixtures.member(trip, fixtures.user(kakaoJunho), "준호", null);
    minji = fixtures.member(trip, fixtures.user(kakaoMinji), "민지", null);
  }

  @Test
  @DisplayName("NT17 민지가 개인 짐 중 하나만 공개하면 그 물품과 무게만 보이고 나머지는 무게 합계만 보인다")
  void 공개한_짐만_보이고_비공개는_수량을_곱한_무게_합계만_보인다() throws Exception {
    create(
        kakaoMinji,
        "{\"category\":\"PERSONAL\",\"name\":\"카메라\",\"weightG\":500,\"quantity\":2,\"visible\":true}");
    create(
        kakaoMinji,
        "{\"category\":\"PERSONAL\",\"name\":\"" + SECRET + "\",\"weightG\":300,\"quantity\":2}");
    create(kakaoMinji, "{\"category\":\"PERSONAL\",\"name\":\"몰래편지\",\"weightG\":100}");
    create(kakaoMinji, "{\"category\":\"PERSONAL\",\"name\":\"무게모름\"}");
    create(kakaoJunho, "{\"category\":\"PERSONAL\",\"name\":\"준호짐\",\"weightG\":900}");

    memberItems(kakaoJunho, minji)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.visibleItems", hasSize(1)))
        .andExpect(jsonPath("$.visibleItems[0].name").value("카메라"))
        .andExpect(jsonPath("$.visibleItems[0].quantity").value(2))
        .andExpect(jsonPath("$.visibleItems[0].weightG").value(500))
        .andExpect(jsonPath("$.privateWeightG").value(700))
        .andExpect(jsonPath("$.baggage").isEmpty())
        .andExpect(jsonPath("$.confirmed").value(false));
  }

  @Test
  @DisplayName("NT17 공개를 켜면 보이고 다시 끄면 합계로 돌아간다")
  void 공개를_바꾸면_다른_멤버의_응답이_따라_바뀐다() throws Exception {
    long id = create(kakaoMinji, "{\"category\":\"PERSONAL\",\"name\":\"카메라\",\"weightG\":500}");
    memberItems(kakaoJunho, minji)
        .andExpect(jsonPath("$.visibleItems", hasSize(0)))
        .andExpect(jsonPath("$.privateWeightG").value(500));

    update(kakaoMinji, id, "{\"version\":0,\"visible\":true}").andExpect(status().isOk());
    memberItems(kakaoJunho, minji)
        .andExpect(jsonPath("$.visibleItems[0].name").value("카메라"))
        .andExpect(jsonPath("$.privateWeightG").value(0));

    update(kakaoMinji, id, "{\"version\":1,\"visible\":false}").andExpect(status().isOk());
    memberItems(kakaoJunho, minji)
        .andExpect(jsonPath("$.visibleItems", hasSize(0)))
        .andExpect(jsonPath("$.privateWeightG").value(500));
  }

  @Test
  @DisplayName("NT18 준호 계정으로 본 민지의 짐 응답에 비공개 짐의 이름·수량·물품별 무게가 없다")
  void 비공개_짐의_이름_수량_물품별_무게가_응답에_없다() throws Exception {
    create(
        kakaoMinji,
        "{\"category\":\"PERSONAL\",\"name\":\"" + SECRET + "\",\"weightG\":4321,\"quantity\":7}");
    create(
        kakaoMinji,
        "{\"category\":\"PERSONAL\",\"name\":\"수건\",\"weightG\":1000,\"visible\":true}");

    String body = memberItems(kakaoJunho, minji).andReturn().getResponse().getContentAsString();

    assertThat(body).doesNotContain(SECRET).doesNotContain("4321").doesNotContain("\"quantity\":7");
    assertThat(body).contains("\"privateWeightG\":30247");
  }

  @Test
  @DisplayName("NT37 다른 멤버의 짐에 개인·공개·필수 짐의 checked가 없고 필수 미체크 이름과 공용 짐 체크만 있다")
  void 공개_짐과_필수_짐의_체크는_없고_필수_미체크와_공용_짐_체크만_있다() throws Exception {
    long camera =
        create(
            kakaoMinji,
            "{\"category\":\"PERSONAL\",\"name\":\"카메라\",\"weightG\":500,\"visible\":true}");
    long passport = create(kakaoMinji, "{\"category\":\"REQUIRED\",\"name\":\"여권\"}");
    create(kakaoMinji, "{\"category\":\"REQUIRED\",\"name\":\"충전기\"}");
    create(kakaoMinji, "{\"category\":\"REQUIRED\",\"name\":\"지갑\"}");
    long towel =
        create(
            kakaoJunho,
            "{\"category\":\"SHARED\",\"name\":\"멀티탭\",\"assigneeMemberId\":" + minji + "}");
    create(
        kakaoJunho, "{\"category\":\"SHARED\",\"name\":\"우산\",\"assigneeMemberId\":" + junho + "}");
    create(kakaoJunho, "{\"category\":\"SHARED\",\"name\":\"선크림\"}");
    jdbc.update("update item set checked = true where id in (?, ?)", camera, towel);
    jdbc.update(
        "update required_item_state set checked = true where item_id = ? and member_id = ?",
        passport,
        minji);
    // 준호의 필수 짐 체크는 민지의 미체크 목록에 영향을 주지 않는다
    jdbc.update("update required_item_state set checked = true where member_id = ?", junho);

    String body =
        memberItems(kakaoJunho, minji)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sharedItems", hasSize(1)))
            .andExpect(jsonPath("$.sharedItems[0].name").value("멀티탭"))
            .andExpect(jsonPath("$.sharedItems[0].checked").value(true))
            .andExpect(jsonPath("$.uncheckedRequiredItemNames", contains("충전기", "지갑")))
            .andExpect(jsonPath("$.visibleItems[0].checked").doesNotExist())
            // 카메라(체크)·여권(체크)·충전기·지갑·멀티탭(체크)
            .andExpect(jsonPath("$.progress.checkedCount").value(3))
            .andExpect(jsonPath("$.progress.totalCount").value(5))
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(body.split("\"checked\"", -1)).as("checked는 공용 짐에만 있다").hasSize(2);
  }

  @Test
  void 확정한_멤버는_confirmed가_true이고_짐이_없으면_진행률은_0_0이다() throws Exception {
    jdbc.update("update member set confirmed_at = now() where id = ?", minji);

    memberItems(kakaoJunho, minji)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.confirmed").value(true))
        .andExpect(jsonPath("$.sharedItems", hasSize(0)))
        .andExpect(jsonPath("$.visibleItems", hasSize(0)))
        .andExpect(jsonPath("$.privateWeightG").value(0))
        .andExpect(jsonPath("$.uncheckedRequiredItemNames", hasSize(0)))
        .andExpect(jsonPath("$.progress.checkedCount").value(0))
        .andExpect(jsonPath("$.progress.totalCount").value(0));
  }

  @Test
  void 자기_memberId도_다른_멤버와_같은_규칙으로_응답한다() throws Exception {
    create(kakaoMinji, "{\"category\":\"PERSONAL\",\"name\":\"" + SECRET + "\",\"weightG\":300}");

    String body =
        memberItems(kakaoMinji, minji)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.privateWeightG").value(300))
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(body).doesNotContain(SECRET);
  }

  @Test
  void 그_방의_나가지_않은_멤버가_아닌_memberId는_404_NOT_FOUND다() throws Exception {
    long otherTrip = fixtures.trip();
    long stranger = fixtures.member(otherTrip, fixtures.user(kakaoJunho + 5), "남", null);
    long left = fixtures.member(trip, fixtures.user(kakaoJunho + 6), "나감", null, Instant.now());

    for (long memberId : new long[] {stranger, left, 9_999_999L}) {
      memberItems(kakaoJunho, memberId)
          .andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("NOT_FOUND"))
          .andExpect(jsonPath("$.message").value("요청 주소를 다시 확인해 주세요."));
    }
  }

  @Test
  void 멤버가_아닌_방은_404_TRIP_NOT_FOUND이고_로그인이_없으면_401이다() throws Exception {
    long outsider = kakaoJunho + 7;
    fixtures.user(outsider);

    memberItems(outsider, minji)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
    mvc.perform(get("/trips/{t}/members/{m}/items", trip, minji))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  private ResultActions memberItems(long kakaoUserId, long memberId) throws Exception {
    return mvc.perform(
        get("/trips/{t}/members/{m}/items", trip, memberId)
            .cookie(Sessions.login(mvc, kakaoUserId)));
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
    return Long.parseLong(json.replaceAll("(?s).*\"id\":(\\d+).*", "$1"));
  }

  private ResultActions update(long kakaoUserId, long id, String body) throws Exception {
    return mvc.perform(
        patch("/trips/{t}/items/{id}", trip, id)
            .cookie(Sessions.login(mvc, kakaoUserId))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }
}
