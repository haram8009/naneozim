package com.naneozim.view;

import static com.naneozim.support.TripFixtures.publicId;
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
    personal(kakaoMinji, "카메라", 500, 2, true);
    personal(kakaoMinji, SECRET, 300, 2, false);
    personal(kakaoMinji, "몰래편지", 100, 1, false);
    personal(kakaoMinji, "무게모름", null, 1, false);
    personal(kakaoJunho, "준호짐", 900, 1, false);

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
    long id = personal(kakaoMinji, "카메라", 500, 1, false);
    memberItems(kakaoJunho, minji).andExpect(jsonPath("$.privateWeightG").value(500));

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
  void 비공개_무게_합계가_int_범위를_넘으면_최댓값으로_자른다() throws Exception {
    personal(kakaoMinji, "벽돌", 1_000_000, 3_000, false);

    memberItems(kakaoJunho, minji).andExpect(jsonPath("$.privateWeightG").value(Integer.MAX_VALUE));
  }

  @Test
  @DisplayName("NT18 준호 계정으로 본 민지의 짐 응답에 비공개 짐의 이름·수량·물품별 무게가 없다")
  void 비공개_짐의_이름_수량_물품별_무게가_본인_것을_봐도_응답에_없다() throws Exception {
    personal(kakaoMinji, SECRET, 4321, 7, false);
    personal(kakaoMinji, "수건", 1000, 1, true);

    String body = body(memberItems(kakaoJunho, minji));

    assertThat(body).doesNotContain(SECRET).doesNotContain("4321").doesNotContain("\"quantity\":7");
    assertThat(body).contains("\"privateWeightG\":30247");
    // 자기 memberId도 같은 규칙이다(log 12/11)
    assertThat(body(memberItems(kakaoMinji, minji))).isEqualTo(body);
  }

  @Test
  @DisplayName("NT37 다른 멤버의 짐에 개인·공개·필수 짐의 checked가 없고 필수 미체크 이름과 공용 짐 체크만 있다")
  void 공개_짐과_필수_짐의_체크는_없고_필수_미체크와_공용_짐_체크만_있다() throws Exception {
    long camera = personal(kakaoMinji, "카메라", 500, 1, true);
    long passport = create(kakaoMinji, "{\"category\":\"REQUIRED\",\"name\":\"여권\"}");
    create(kakaoMinji, "{\"category\":\"REQUIRED\",\"name\":\"충전기\"}");
    create(kakaoMinji, "{\"category\":\"REQUIRED\",\"name\":\"지갑\"}");
    long multitap = shared("멀티탭", minji);
    shared("우산", junho);
    shared("선크림", null);
    jdbc.update("update item set checked = true where id in (?, ?)", camera, multitap);
    jdbc.update(
        "update required_item_state set checked = true where item_id = ? and member_id = ?",
        passport,
        minji);
    // 준호의 필수 짐 체크는 민지의 미체크 목록에 영향을 주지 않는다
    jdbc.update("update required_item_state set checked = true where member_id = ?", junho);
    jdbc.update("update member set confirmed_at = now() where id = ?", minji);

    String body =
        body(
            memberItems(kakaoJunho, minji)
                .andExpect(jsonPath("$.sharedItems", hasSize(1)))
                .andExpect(jsonPath("$.sharedItems[0].name").value("멀티탭"))
                .andExpect(jsonPath("$.sharedItems[0].checked").value(true))
                .andExpect(jsonPath("$.uncheckedRequiredItemNames", contains("충전기", "지갑")))
                // 카메라(체크)·여권(체크)·충전기·지갑·멀티탭(체크)
                .andExpect(jsonPath("$.progress.checkedCount").value(3))
                .andExpect(jsonPath("$.progress.totalCount").value(5))
                .andExpect(jsonPath("$.confirmed").value(true)));

    assertThat(body.split("\"checked\"", -1)).as("checked는 공용 짐에만 있다").hasSize(2);
  }

  @Test
  void 그_방의_나가지_않은_멤버가_아니면_NOT_FOUND_멤버가_아닌_방은_TRIP_NOT_FOUND_비로그인은_401이다() throws Exception {
    long otherTrip = fixtures.trip();
    long stranger = fixtures.member(otherTrip, fixtures.user(kakaoJunho + 5), "남", null);
    long left = fixtures.member(trip, fixtures.user(kakaoJunho + 6), "나감", null, Instant.now());

    for (long memberId : new long[] {stranger, left, 9_999_999L}) {
      memberItems(kakaoJunho, memberId)
          .andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("NOT_FOUND"))
          .andExpect(jsonPath("$.message").value("요청 주소를 다시 확인해 주세요."));
    }
    memberItems(kakaoJunho + 7, minji)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
    mvc.perform(get("/trips/{t}/members/{m}/items", publicId(trip), minji))
        .andExpect(status().isUnauthorized());
  }

  private long personal(
      long kakaoUserId, String name, Integer weightG, int quantity, boolean visible)
      throws Exception {
    String weight = weightG == null ? "" : ",\"weightG\":" + weightG;
    return create(
        kakaoUserId,
        "{\"category\":\"PERSONAL\",\"name\":\"%s\",\"quantity\":%d,\"visible\":%b%s}"
            .formatted(name, quantity, visible, weight));
  }

  private long shared(String name, Long assignee) throws Exception {
    String to = assignee == null ? "" : ",\"assigneeMemberId\":" + assignee;
    return create(kakaoJunho, "{\"category\":\"SHARED\",\"name\":\"%s\"%s}".formatted(name, to));
  }

  private static String body(ResultActions result) throws Exception {
    return result.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
  }

  private ResultActions memberItems(long kakaoUserId, long memberId) throws Exception {
    return mvc.perform(
        get("/trips/{t}/members/{m}/items", publicId(trip), memberId)
            .cookie(Sessions.login(mvc, kakaoUserId)));
  }

  private long create(long kakaoUserId, String body) throws Exception {
    String json =
        mvc.perform(
                post("/trips/{t}/items", publicId(trip))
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
        patch("/trips/{t}/items/{id}", publicId(trip), id)
            .cookie(Sessions.login(mvc, kakaoUserId))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }
}
