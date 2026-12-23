package com.naneozim.onboarding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 여행방 만들기(api.md 여행방·초대·참여, S1, NT01~03, NT54). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class CreateTripApiTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(1_000_070_000);
  private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Seoul"));

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  @Test
  @DisplayName("NT01 필수 정보를 모두 넣으면 방이 생기고 만든 사람이 방장이자 첫 멤버다")
  void 방을_만들면_방장_초대_기본_목록이_함께_생긴다() throws Exception {
    long kakao = KAKAO_IDS.incrementAndGet();
    long tripId =
        createdTripId(
            kakao, body(" 오사카 ", "INTERNATIONAL", TODAY.plusDays(9), TODAY.plusDays(12), " 하람 "));

    Map<String, Object> trip = jdbc.queryForMap("select * from trip where id = ?", tripId);
    assertThat(trip.get("destination")).isEqualTo("오사카");
    assertThat(trip.get("route")).isEqualTo("INTERNATIONAL");
    assertThat(trip.get("lodging_type")).isNull();
    // 멤버가 둘 이상이면 queryForMap이 실패한다: 방장 혼자다
    Map<String, Object> host = jdbc.queryForMap("select * from member where trip_id = ?", tripId);
    assertThat(trip.get("host_member_id")).isEqualTo(host.get("id"));
    assertThat(host.get("name")).isEqualTo("하람");
    assertThat(host.get("last_opened_at")).as("만든 방을 마지막으로 연 방으로").isNotNull();
    assertThat(
            jdbc.queryForObject(
                "select token from invite where trip_id = ? and revoked_at is null",
                String.class,
                tripId))
        .as("128비트 이상, base64url")
        .matches("[A-Za-z0-9_-]{22,}");
    // 목록 내용은 DefaultItemListTest가 본다. 여기서는 공용·필수(방장의 값)·개인 짐이 모두 생겼는지만
    assertThat(
            jdbc.queryForList(
                """
                select distinct category from item where trip_id = ?
                  and (category <> 'REQUIRED' or exists (select 1 from required_item_state s
                       where s.item_id = item.id and s.member_id = ?))
                """,
                String.class,
                tripId,
                host.get("id")))
        .containsExactlyInAnyOrder("SHARED", "REQUIRED", "PERSONAL");
  }

  @Test
  @DisplayName("NT03·NT54 당일치기와 오늘 출발하는 방도 만들 수 있다")
  void 당일치기와_오늘_출발은_만들_수_있다() throws Exception {
    createdTripId(KAKAO_IDS.incrementAndGet(), body("강릉", "DOMESTIC", TODAY, TODAY, "민지"));
  }

  @Test
  @DisplayName("NT02·NT54 날짜 규칙이나 이름 길이를 어기면 만들 수 없고 이유를 알려 준다")
  void 날짜와_이름_규칙을_어기면_이유를_알려_준다() throws Exception {
    LocalDate tomorrow = TODAY.plusDays(1);
    rejected(body("부산", "DOMESTIC", TODAY.minusDays(1), TODAY, "민지"), "지난 날짜는 출발일로 고를 수 없어요.");
    rejected(body("부산", "DOMESTIC", tomorrow, TODAY, "민지"), "종료일은 출발일과 같거나 뒤여야 해요.");
    rejected(body("부산", "DOMESTIC", tomorrow, tomorrow, "  "), "이름은 1~10자로 써 주세요.");
    rejected(body("부산", "DOMESTIC", tomorrow, tomorrow, "가".repeat(11)), "이름은 1~10자로 써 주세요.");
    // 코드 포인트로 센다: 이모지 10개는 10자
    createdTripId(
        KAKAO_IDS.incrementAndGet(), body("부산", "DOMESTIC", tomorrow, tomorrow, "😀".repeat(10)));
  }

  @Test
  @DisplayName("NT02 필수 값이 빠지거나 목적지가 공백뿐이거나 20자를 넘으면 만들 수 없다")
  void 필수_값이_없으면_거부한다() throws Exception {
    String valid = body("부산", "DOMESTIC", TODAY, TODAY, "민지");
    for (String name : new String[] {"   ", "가".repeat(31)}) {
      rejected(valid.replace("{", "{\"tripName\":\"" + name + "\","), "입력한 내용을 다시 확인해 주세요.");
    }
    for (String key : new String[] {"destination", "route", "startDate", "endDate", "hostName"}) {
      // 맨 끝 키를 지울 때 남는 쉼표도 지워 올바른 JSON에서 키만 빠지게 한다
      String missing = valid.replaceFirst("\"" + key + "\":\"[^\"]*\",?", "").replace(",}", "}");
      rejected(missing, "입력한 내용을 다시 확인해 주세요.");
    }
    rejected(body("   ", "DOMESTIC", TODAY, TODAY, "민지"), "입력한 내용을 다시 확인해 주세요.");
    rejected(body("가".repeat(21), "DOMESTIC", TODAY, TODAY, "민지"), "입력한 내용을 다시 확인해 주세요.");
  }

  @Test
  void 로그인하지_않으면_401이다() throws Exception {
    mvc.perform(
            post("/trips")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("부산", "DOMESTIC", TODAY, TODAY, "민지")))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  @Test
  void 이미지_번호가_범위_밖이거나_소수면_거절한다() throws Exception {
    String json = body("제주", "DOMESTIC", TODAY, TODAY, "민지");
    for (String value : new String[] {"0", "21", "1.5"}) {
      create(KAKAO_IDS.incrementAndGet(), json.replace("{", "{\"coverId\":" + value + ","))
          .andExpect(status().isBadRequest());
    }
  }

  private long createdTripId(long kakao, String json) throws Exception {
    String response =
        create(kakao, json)
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return TripFixtures.adopt(jdbc, JsonPath.read(response, "$.tripId"));
  }

  private ResultActions create(long kakao, String json) throws Exception {
    return mvc.perform(
        post("/trips")
            .cookie(Sessions.login(mvc, kakao))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(json));
  }

  /** 거부한 요청은 아무것도 만들지 않는다: 새 사용자로 보내고 멤버 행이 없는지 본다. */
  private void rejected(String json, String message) throws Exception {
    long kakao = KAKAO_IDS.incrementAndGet();
    create(kakao, json)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.message").value(message));
    assertThat(
            jdbc.queryForObject(
                "select count(*) from member m join app_user u on u.id = m.user_id"
                    + " where u.kakao_user_id = ?",
                Integer.class,
                kakao))
        .isZero();
  }

  private static String body(
      String destination, String route, LocalDate start, LocalDate end, String hostName) {
    return """
        {"destination":"%s","route":"%s","startDate":"%s","endDate":"%s","hostName":"%s"}
        """
        .formatted(destination, route, start, end, hostName);
  }
}
