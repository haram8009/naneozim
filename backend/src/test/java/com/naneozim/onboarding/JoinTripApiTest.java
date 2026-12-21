package com.naneozim.onboarding;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.Concurrent;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 초대 링크로 참여(api.md 여행방·초대·참여, S3, NT09·NT11~13). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class JoinTripApiTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(1_300_100_000);
  private static final LocalDate START = LocalDate.now(ZoneId.of("Asia/Seoul")).plusDays(9);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  TripFixtures fixtures;
  long tripId;
  String token;

  @BeforeEach
  void setUp() throws Exception {
    fixtures = new TripFixtures(jdbc);
    String created =
        mvc.perform(
                post("/trips")
                    .cookie(login())
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {"destination":"오사카","route":"INTERNATIONAL","startDate":"%s",
                         "endDate":"%s","hostName":"하람"}
                        """
                            .formatted(START, START.plusDays(3))))
            .andReturn()
            .getResponse()
            .getContentAsString();
    tripId = TripFixtures.adopt(jdbc, JsonPath.read(created, "$.tripId"));
    token = jdbc.queryForObject("select token from invite where trip_id = ?", String.class, tripId);
  }

  @Test
  @DisplayName("NT09 이름을 넣어 참여하면 멤버가 되고 필수 짐 값이 생긴다. 개인 짐은 참여한 뒤 고른다(AI·T)")
  void 참여하면_멤버와_필수_짐_값이_생긴다() throws Exception {
    Cookie minji = login();
    long memberId = joinedMemberId(join(minji, " 민지 ").andExpect(status().isCreated()));

    assertThat(
            jdbc.queryForMap(
                "select name, trip_id, last_opened_at is not null as opened from member where id = ?",
                memberId))
        .containsEntry("name", "민지")
        .containsEntry("trip_id", tripId)
        .containsEntry("opened", true);
    assertThat(count("select count(*) from required_item_state where member_id = ?", memberId))
        .isPositive()
        .isEqualTo(count("select count(*) from item where trip_id = ? and category = 'REQUIRED'"));
    assertThat(personalItems(memberId)).isZero();
    assertThat(
            jdbc.queryForObject(
                "select initial_items_chosen_at is null from member where id = ?",
                Boolean.class,
                memberId))
        .as("개인 짐을 고를 차례")
        .isTrue();

    // NT12 이미 멤버면 이름을 검사하지 않고 같은 응답을 200으로 준다
    join(minji, "하람")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.tripId").value(TripFixtures.publicId(tripId)))
        .andExpect(jsonPath("$.memberId").value(memberId));
  }

  @Test
  @DisplayName("NT11 빈 이름, 공백, 11자, 이미 있는 이름은 참여할 수 없고 이유를 알려 준다")
  void 이름_규칙을_어기면_참여할_수_없다() throws Exception {
    Cookie minji = login();
    for (String name : new String[] {"", "   ", "가".repeat(11)}) {
      join(minji, name)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
          .andExpect(jsonPath("$.message").value("이름은 1~10자로 써 주세요."));
    }
    send(minji, token, "{}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    for (String name : new String[] {"하람", " 하람 "}) {
      join(minji, name)
          .andExpect(status().isConflict())
          .andExpect(jsonPath("$.code").value("MEMBER_NAME_DUPLICATE"))
          .andExpect(jsonPath("$.message").value("이미 쓰고 있는 이름이에요."));
    }
    assertThat(activeMembers()).isEqualTo(1);
  }

  @Test
  @DisplayName("6명인 방에는 참여할 수 없다")
  void 여섯_명이면_참여할_수_없다() throws Exception {
    addMembers("민지", "수아", "도윤", "서연", "지호");
    join(login(), "유나")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("TRIP_FULL"))
        .andExpect(jsonPath("$.message").value("인원이 가득 찼어요."));
  }

  @Test
  @DisplayName("NT13 5명인 방에 2명이 동시에 참여하면 1명만 성공하고 다른 사람은 인원 안내를 받는다")
  void 동시에_참여하면_인원을_넘지_않는다() throws Exception {
    addMembers("민지", "수아", "도윤", "서연");
    assertThat(concurrentJoins("새멤버0", "새멤버1")).containsExactlyInAnyOrder("201", "TRIP_FULL");
    assertThat(activeMembers()).isEqualTo(6);
  }

  @Test
  @DisplayName("같은 이름으로 동시에 참여하면 1명만 성공하고 500이 나지 않는다")
  void 같은_이름으로_동시에_참여하면_한_명만_성공한다() throws Exception {
    assertThat(concurrentJoins("유나", "유나"))
        .containsExactlyInAnyOrder("201", "MEMBER_NAME_DUPLICATE");
  }

  @Test
  @DisplayName("같은 사람이 같은 링크로 동시에 두 번 참여하면 멤버 하나와 필수 짐 값 한 벌만 생긴다")
  void 같은_사람이_동시에_두_번_참여하면_멤버_하나와_필수_짐_값_한_벌만_생긴다() throws Exception {
    Cookie minji = login();
    String[] names = {"민지", "민지2"};
    List<MockHttpServletResponse> responses = joinAtOnce(List.of(minji, minji), names);

    assertThat(responses)
        .extracting(MockHttpServletResponse::getStatus)
        .containsExactlyInAnyOrder(201, 200);
    List<Long> memberIds = new ArrayList<>();
    for (MockHttpServletResponse response : responses) {
      memberIds.add(
          ((Number) JsonPath.read(response.getContentAsString(), "$.memberId")).longValue());
    }
    long memberId = memberIds.get(0);
    assertThat(memberIds).containsOnly(memberId);
    assertThat(activeMembers()).isEqualTo(2);
    // 이름은 201을 받은 요청의 값이다. 200은 이미 멤버라 이름을 보지 않는다(NT12)
    String winner = names[responses.get(0).getStatus() == 201 ? 0 : 1];
    assertThat(jdbc.queryForObject("select name from member where id = ?", String.class, memberId))
        .isEqualTo(winner);
    assertThat(count("select count(*) from required_item_state where member_id = ?", memberId))
        .isEqualTo(count("select count(*) from item where trip_id = ? and category = 'REQUIRED'"));
    assertThat(personalItems(memberId)).isZero();
  }

  /** 새 사람마다 이름 하나로 동시에 참여한다. 성공은 상태 코드, 실패는 오류 code. */
  private List<String> concurrentJoins(String... names) throws Exception {
    List<Cookie> people = new ArrayList<>();
    for (String ignored : names) {
      people.add(login());
    }
    List<String> outcomes = new ArrayList<>();
    for (MockHttpServletResponse response : joinAtOnce(people, names)) {
      outcomes.add(
          response.getStatus() < 300
              ? String.valueOf(response.getStatus())
              : JsonPath.read(response.getContentAsString(), "$.code"));
    }
    return outcomes;
  }

  /** people[i]가 names[i]로 한꺼번에 참여한다. 응답은 보낸 순서대로. */
  private List<MockHttpServletResponse> joinAtOnce(List<Cookie> people, String... names)
      throws Exception {
    List<Callable<MockHttpServletResponse>> joins = new ArrayList<>();
    for (int i = 0; i < names.length; i++) {
      Cookie person = people.get(i);
      String name = names[i];
      joins.add(() -> join(person, name).andReturn().getResponse());
    }
    return Concurrent.atOnce(joins);
  }

  @Test
  @DisplayName("나간 멤버가 다시 참여하면 같은 멤버 행을 이어 쓰고 개인 짐과 고른 기록이 그대로다")
  void 나간_멤버는_같은_행으로_다시_참여한다() throws Exception {
    Cookie minji = login();
    long memberId = joinedMemberId(join(minji, "민지"));
    mvc.perform(
            post("/trips/{t}/me/initial-items", publicId(tripId))
                .cookie(minji)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"catalogItemIds\":[%d]}"
                        .formatted(
                            jdbc.queryForObject(
                                "select id from catalog_item where name = '속옷'", Long.class))))
        .andExpect(status().isNoContent());
    long personal = personalItems(memberId);
    assertThat(personal).isEqualTo(1);
    Object chosenAt =
        jdbc.queryForObject(
            "select initial_items_chosen_at from member where id = ?", Object.class, memberId);
    jdbc.update("update member set left_at = now(), confirmed_at = now() where id = ?", memberId);
    // 나간 동안 생긴 필수 짐: 다시 참여하면 값 행이 생긴다
    jdbc.update(
        "insert into item (trip_id, category, name, version, created_at, updated_at)"
            + " values (?, 'REQUIRED', '여권 사본', 0, now(), now())",
        tripId);
    // 나간 사람은 미리보기에서 멤버로 보지 않는다
    mvc.perform(get("/invites/{token}", token).cookie(minji))
        .andExpect(jsonPath("$.joinedTripId").isEmpty());

    join(minji, "민지2")
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.memberId").value(memberId));

    assertThat(
            jdbc.queryForMap(
                "select name, left_at, confirmed_at from member where id = ?", memberId))
        .containsEntry("name", "민지2")
        .containsEntry("left_at", null)
        .containsEntry("confirmed_at", null);
    assertThat(personalItems(memberId)).isEqualTo(personal);
    assertThat(
            jdbc.queryForObject(
                "select initial_items_chosen_at from member where id = ?", Object.class, memberId))
        .isEqualTo(chosenAt);
    assertThat(count("select count(*) from required_item_state where member_id = ?", memberId))
        .isEqualTo(count("select count(*) from item where trip_id = ? and category = 'REQUIRED'"));
  }

  @Test
  @DisplayName("열 수 없는 토큰은 404, 로그인하지 않으면 401이다")
  void 참여의_404와_401() throws Exception {
    send(login(), "nope", "{\"name\":\"민지\"}")
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("INVITE_NOT_FOUND"));
    send(null, token, "{\"name\":\"민지\"}")
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  private Cookie login() throws Exception {
    return Sessions.login(mvc, KAKAO_IDS.incrementAndGet());
  }

  private ResultActions join(Cookie person, String name) throws Exception {
    return send(person, token, "{\"name\":\"%s\"}".formatted(name));
  }

  /** person이 null이면 로그인하지 않고 보낸다. */
  private ResultActions send(Cookie person, String inviteToken, String json) throws Exception {
    var request =
        post("/invites/{token}/join", inviteToken)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(json);
    return mvc.perform(person == null ? request : request.cookie(person));
  }

  private static long joinedMemberId(ResultActions result) throws Exception {
    return ((Number)
            JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.memberId"))
        .longValue();
  }

  private void addMembers(String... names) {
    for (String name : names) {
      fixtures.member(tripId, fixtures.user(KAKAO_IDS.incrementAndGet()), name, null);
    }
  }

  private int personalItems(long memberId) {
    return count(
        "select count(*) from item where category = 'PERSONAL' and owner_member_id = ?", memberId);
  }

  private int activeMembers() {
    return count("select count(*) from member where trip_id = ? and left_at is null");
  }

  /** 이 방에서 센다. */
  private int count(String sql) {
    return jdbc.queryForObject(sql, Integer.class, tripId);
  }

  private int count(String sql, long id) {
    return jdbc.queryForObject(sql, Integer.class, id);
  }
}
