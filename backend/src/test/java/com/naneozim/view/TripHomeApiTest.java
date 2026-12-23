package com.naneozim.view;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.greaterThan;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

// 여행방 홈과 방문 기록(api.md 여행방·초대·참여, S1, S3, NT01, NT08). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class TripHomeApiTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(1_000_080_000);
  private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Seoul"));

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  TripFixtures fixtures;
  long kakaoHost;
  long tripId;
  long hostId;

  @BeforeEach
  void setUp() throws Exception {
    fixtures = new TripFixtures(jdbc);
    kakaoHost = KAKAO_IDS.incrementAndGet();
    String body =
        """
        {"destination":"오사카","route":"INTERNATIONAL","startDate":"%s","endDate":"%s","hostName":"하람","coverId":1}
        """
            .formatted(TODAY.plusDays(9), TODAY.plusDays(12));
    String created =
        mvc.perform(
                post("/trips")
                    .cookie(Sessions.login(mvc, kakaoHost))
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    tripId = TripFixtures.adopt(jdbc, JsonPath.read(created, "$.tripId"));
    hostId =
        jdbc.queryForObject("select host_member_id from trip where id = ?", Long.class, tripId);
  }

  @Test
  @DisplayName("NT01 방을 만든 방장의 홈에 여행 정보, D-day, 방장 표시와 기본 공용 짐이 보인다")
  void 방장의_홈() throws Exception {
    home(kakaoHost)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.trip.id").value(TripFixtures.publicId(tripId)))
        .andExpect(jsonPath("$.trip.destination").value("오사카"))
        .andExpect(jsonPath("$.trip.route").value("INTERNATIONAL"))
        .andExpect(jsonPath("$.trip.startDate").value(TODAY.plusDays(9).toString()))
        .andExpect(jsonPath("$.trip.coverId").value(1))
        .andExpect(jsonPath("$.trip.dDay").value(9))
        .andExpect(jsonPath("$.me.memberId").value(hostId))
        .andExpect(jsonPath("$.me.isHost").value(true))
        .andExpect(jsonPath("$.members.length()").value(1))
        .andExpect(jsonPath("$.members[0].name").value("하람"))
        .andExpect(jsonPath("$.members[0].isHost").value(true))
        // 노선 기준 기본 공용 짐이 담당자 없이, 챙기지 않은 채 들어 있다. 지출이 없으면 여행 금액은 0
        .andExpect(jsonPath("$.sharedItems.length()").value(greaterThan(0)))
        .andExpect(jsonPath("$.sharedItems[0].assigneeMemberId").isEmpty())
        .andExpect(jsonPath("$.sharedProgress.checkedCount").value(0))
        .andExpect(jsonPath("$.tripAmountWon").value(0));
  }

  @Test
  void 다른_멤버의_홈에는_방장이_아니라고_나오고_나간_멤버는_빠진다() throws Exception {
    long kakaoMinji = KAKAO_IDS.incrementAndGet();
    long minji = fixtures.member(tripId, fixtures.user(kakaoMinji), "민지", null);
    fixtures.member(tripId, fixtures.user(KAKAO_IDS.incrementAndGet()), "준호", null, Instant.now());

    home(kakaoMinji)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.me.memberId").value(minji))
        .andExpect(jsonPath("$.me.isHost").value(false))
        .andExpect(jsonPath("$.members.length()").value(2))
        .andExpect(jsonPath("$.members[0].memberId").value(hostId))
        .andExpect(jsonPath("$.members[1].name").value("민지"))
        .andExpect(jsonPath("$.members[1].isHost").value(false));
  }

  @Test
  @DisplayName("NT18 다른 멤버의 비공개 짐 이름은 홈 응답 어디에도 없다")
  void 홈에는_남의_비공개_짐이_없다() throws Exception {
    long minji = fixtures.member(tripId, fixtures.user(KAKAO_IDS.incrementAndGet()), "민지", null);
    jdbc.update(
        """
        insert into item (trip_id, category, name, owner_member_id, quantity, weight_g,
                          weight_estimated, location, visible, checked, version, created_at, updated_at)
        values (?, 'PERSONAL', 'NT18-표식', ?, 77, 7777, false, 'CHECKED', false, false, 0, now(), now())
        """,
        tripId,
        minji);

    String json =
        home(kakaoHost).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    assertThat(json).doesNotContain("NT18-표식", "7777");
  }

  @Test
  @DisplayName("NT08 참여하지 않은 계정과 나간 멤버는 없는 방과 같은 404, 비로그인은 401")
  void 비멤버와_비로그인은_홈을_볼_수_없다() throws Exception {
    String missing =
        mvc.perform(
                get("/trips/{t}", publicId(99_999_999_999L)).cookie(Sessions.login(mvc, kakaoHost)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"))
            .andReturn()
            .getResponse()
            .getContentAsString();
    long kakaoLeft = KAKAO_IDS.incrementAndGet();
    fixtures.member(tripId, fixtures.user(kakaoLeft), "준호", null, Instant.now());
    // 비멤버와 나간 멤버는 없는 방과 본문까지 같다(존재 숨김)
    for (long kakao : new long[] {KAKAO_IDS.incrementAndGet(), kakaoLeft}) {
      String body =
          home(kakao)
              .andExpect(status().isNotFound())
              .andReturn()
              .getResponse()
              .getContentAsString();
      assertThat(body).isEqualTo(missing);
      visit(kakao).andExpect(status().isNotFound());
    }
    mvc.perform(get("/trips/{t}", publicId(tripId)))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  @Test
  void 방문을_기록하면_마지막으로_연_때가_바뀐다() throws Exception {
    jdbc.update("update member set last_opened_at = null where id = ?", hostId);

    visit(kakaoHost).andExpect(status().isNoContent());

    assertThat(
            jdbc.queryForObject(
                "select last_opened_at from member where id = ?", Instant.class, hostId))
        .isNotNull();
  }

  @Test
  void 비멤버의_방문_기록은_404_비로그인은_401이다() throws Exception {
    visit(KAKAO_IDS.incrementAndGet())
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
    mvc.perform(post("/trips/{t}/visits", publicId(tripId)).with(csrf()))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  private org.springframework.test.web.servlet.ResultActions home(long kakao) throws Exception {
    return mvc.perform(get("/trips/{t}", publicId(tripId)).cookie(Sessions.login(mvc, kakao)));
  }

  private org.springframework.test.web.servlet.ResultActions visit(long kakao) throws Exception {
    return mvc.perform(
        post("/trips/{t}/visits", publicId(tripId))
            .cookie(Sessions.login(mvc, kakao))
            .with(csrf()));
  }
}
