package com.naneozim.onboarding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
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
    tripId = ((Number) JsonPath.read(created, "$.tripId")).longValue();
    token = jdbc.queryForObject("select token from invite where trip_id = ?", String.class, tripId);
  }

  @Test
  @DisplayName("NT09 이름을 넣어 참여하면 멤버가 되고 필수 짐 값과 개인 짐 기본 목록이 생긴다")
  void 참여하면_멤버와_기본_목록이_생긴다() throws Exception {
    Cookie minji = login();
    long memberId = joinedMemberId(join(minji, " 민지 ").andExpect(status().isCreated()));

    assertThat(jdbc.queryForMap("select name, trip_id from member where id = ?", memberId))
        .containsEntry("name", "민지")
        .containsEntry("trip_id", tripId);
    assertThat(
            jdbc.queryForObject(
                "select last_opened_at from member where id = ?", Instant.class, memberId))
        .isNotNull();
    assertThat(count("select count(*) from required_item_state where member_id = ?", memberId))
        .isPositive()
        .isEqualTo(count("select count(*) from item where trip_id = ? and category = 'REQUIRED'"));
    assertThat(
            count(
                "select count(*) from item where category = 'PERSONAL' and owner_member_id = ?",
                memberId))
        .isPositive();

    // NT12 이미 멤버면 이름을 검사하지 않고 같은 응답을 200으로 준다
    join(minji, "하람")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.tripId").value(tripId))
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
    mvc.perform(
            post("/invites/{token}/join", token)
                .cookie(minji)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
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
  @DisplayName("NT13 5명인 방에 2명이 동시에 참여하면 1명만 성공한다")
  void 동시에_참여하면_인원을_넘지_않는다() throws Exception {
    addMembers("민지", "수아", "도윤", "서연");
    Cookie[] people = {login(), login()};
    CountDownLatch start = new CountDownLatch(1);
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      List<Future<MockHttpServletResponse>> results = new ArrayList<>();
      for (int i = 0; i < 2; i++) {
        Cookie person = people[i];
        String name = "새멤버" + i;
        results.add(
            pool.submit(
                () -> {
                  start.await();
                  return join(person, name).andReturn().getResponse();
                }));
      }
      start.countDown();
      List<Integer> statuses = new ArrayList<>();
      for (Future<MockHttpServletResponse> result : results) {
        statuses.add(result.get(20, TimeUnit.SECONDS).getStatus());
      }
      assertThat(statuses).containsExactlyInAnyOrder(201, 409);
    } finally {
      pool.shutdownNow();
    }
    assertThat(activeMembers()).isEqualTo(6);
  }

  @Test
  @DisplayName("나간 멤버가 다시 참여하면 같은 멤버 행을 이어 쓰고 개인 짐은 두 벌이 되지 않는다")
  void 나간_멤버는_같은_행으로_다시_참여한다() throws Exception {
    Cookie minji = login();
    long memberId = joinedMemberId(join(minji, "민지"));
    long personal =
        count(
            "select count(*) from item where owner_member_id = ? and category = 'PERSONAL'",
            memberId);
    jdbc.update("update member set left_at = now(), confirmed_at = now() where id = ?", memberId);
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
    assertThat(
            count(
                "select count(*) from item where owner_member_id = ? and category = 'PERSONAL'",
                memberId))
        .isEqualTo(personal);
  }

  @Test
  @DisplayName("열 수 없는 토큰은 404, 로그인하지 않으면 401이다")
  void 참여의_404와_401() throws Exception {
    mvc.perform(
            post("/invites/{token}/join", "nope")
                .cookie(login())
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"민지\"}"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("INVITE_NOT_FOUND"));
    mvc.perform(
            post("/invites/{token}/join", token)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"민지\"}"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  private Cookie login() throws Exception {
    return Sessions.login(mvc, KAKAO_IDS.incrementAndGet());
  }

  private ResultActions join(Cookie person, String name) throws Exception {
    return mvc.perform(
        post("/invites/{token}/join", token)
            .cookie(person)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"%s\"}".formatted(name)));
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
