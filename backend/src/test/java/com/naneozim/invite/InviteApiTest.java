package com.naneozim.invite;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;

// 초대 링크 조회·미리보기·이름 입력 조회(api.md 여행방·초대·참여, S2·S3). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class InviteApiTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(1_300_000_000);
  private static final LocalDate START = LocalDate.now(ZoneId.of("Asia/Seoul")).plusDays(9);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  TripFixtures fixtures;
  Cookie host;
  long tripId;
  String token;

  @BeforeEach
  void setUp() throws Exception {
    fixtures = new TripFixtures(jdbc);
    host = Sessions.login(mvc, KAKAO_IDS.incrementAndGet());
    tripId = createTrip(host);
    token = inviteToken(tripId);
  }

  private long createTrip(Cookie user) throws Exception {
    String created =
        mvc.perform(
                post("/trips")
                    .cookie(user)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {"destination":"오사카","route":"INTERNATIONAL","startDate":"%s",
                         "endDate":"%s","hostName":"하람","coverId":20}
                        """
                            .formatted(START, START.plusDays(3))))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return TripFixtures.adopt(jdbc, JsonPath.read(created, "$.tripId"));
  }

  private String inviteToken(long trip) {
    return jdbc.queryForObject("select token from invite where trip_id = ?", String.class, trip);
  }

  @Test
  @DisplayName("NT04 멤버는 방 ID가 없는 토큰 링크를 받는다")
  void 멤버는_토큰이_든_초대_링크를_받는다() throws Exception {
    mvc.perform(get("/trips/{tripId}/invite", publicId(tripId)).cookie(host))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.inviteUrl").value("http://localhost:5173/invites/" + token));
    // 방 ID가 없다는 것은 InviteIssuer가 tripId 없이 32바이트 무작위 값만 쓰는 구조로 보장한다.
    // 여기서는 그 결과가 256비트 base64url 형식이고 방마다 다른지만 본다(#273).
    assertThat(token).matches("[A-Za-z0-9_-]{43}");
    assertThat(inviteToken(createTrip(host))).isNotEqualTo(token);
  }

  @Test
  @DisplayName("멤버가 아니면 초대 링크를 받을 수 없고 없는 방과 같은 응답이다")
  void 멤버가_아니면_초대_링크는_404다() throws Exception {
    Cookie stranger = Sessions.login(mvc, KAKAO_IDS.incrementAndGet());
    String notMember =
        mvc.perform(get("/trips/{tripId}/invite", publicId(tripId)).cookie(stranger))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"))
            .andReturn()
            .getResponse()
            .getContentAsString();
    mvc.perform(get("/trips/{tripId}/invite", publicId(99_999_999_999L)).cookie(stranger))
        .andExpect(status().isNotFound())
        .andExpect(content().json(notMember, JsonCompareMode.STRICT));
    mvc.perform(get("/trips/{tripId}/invite", publicId(tripId)))
        .andExpect(status().isUnauthorized());
  }

  @Test
  @DisplayName("NT07·NT08 로그인 없이 연 미리보기는 개요와 full만 담는다")
  void 미리보기는_개요와_full만_담는다() throws Exception {
    // 멤버 이름·인원·금액·짐이 없다: 키를 모두 비교한다
    mvc.perform(get("/invites/{token}", token))
        .andExpect(status().isOk())
        .andExpect(
            content()
                .json(
                    """
                    {"destination":"오사카","startDate":"%s","endDate":"%s",
                     "coverId":20,"full":false,"joinedTripId":null}
                    """
                        .formatted(START, START.plusDays(3)),
                    JsonCompareMode.STRICT));
  }

  @Test
  @DisplayName("NT12 이미 참여한 사람이 미리보기를 열면 joinedTripId를 받는다")
  void 이미_멤버면_미리보기에_joinedTripId가_있다() throws Exception {
    mvc.perform(get("/invites/{token}", token).cookie(host))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.joinedTripId").value(TripFixtures.publicId(tripId)));

    Cookie stranger = Sessions.login(mvc, KAKAO_IDS.incrementAndGet());
    // 로그인한 비멤버도 비로그인과 같은 키만 받는다(NT08)
    String anonymous =
        mvc.perform(get("/invites/{token}", token)).andReturn().getResponse().getContentAsString();
    mvc.perform(get("/invites/{token}", token).cookie(stranger))
        .andExpect(content().json(anonymous, JsonCompareMode.STRICT));
  }

  @Test
  @DisplayName("NT06 없는 토큰, 폐기된 토큰, 닫힌 방의 토큰은 모두 같은 404다")
  void 열_수_없는_토큰은_모두_같은_404다() throws Exception {
    String changed = (token.charAt(0) == 'A' ? 'B' : 'A') + token.substring(1);
    expectInviteNotFound(changed);

    jdbc.update("update invite set revoked_at = now() where trip_id = ?", tripId);
    expectInviteNotFound(token);

    long closed = fixtures.trip(java.time.Instant.now());
    jdbc.update(
        "insert into invite (trip_id, token, created_at) values (?, ?, now())",
        closed,
        "closed-" + closed);
    expectInviteNotFound("closed-" + closed);
  }

  @Test
  @DisplayName("이름 입력 조회는 나가지 않은 멤버의 이름과 인원 마감을 준다")
  void 이름_입력_조회는_멤버_이름과_full을_준다() throws Exception {
    long left = fixtures.user(KAKAO_IDS.incrementAndGet());
    fixtures.member(tripId, left, "나간사람", null, java.time.Instant.now());
    for (String name : new String[] {"민지", "수아", "도윤", "서연"}) {
      fixtures.member(tripId, fixtures.user(KAKAO_IDS.incrementAndGet()), name, null);
    }
    Cookie stranger = Sessions.login(mvc, KAKAO_IDS.incrementAndGet());

    mvc.perform(get("/invites/{token}/members", token).cookie(stranger))
        .andExpect(status().isOk())
        .andExpect(
            content()
                .json(
                    """
                    {"memberNames":["하람","민지","수아","도윤","서연"],"full":false,
                     "joinedTripId":null}
                    """,
                    JsonCompareMode.STRICT));

    fixtures.member(tripId, fixtures.user(KAKAO_IDS.incrementAndGet()), "지호", null);
    mvc.perform(get("/invites/{token}/members", token).cookie(stranger))
        .andExpect(jsonPath("$.full").value(true));
    mvc.perform(get("/invites/{token}", token)).andExpect(jsonPath("$.full").value(true));
    mvc.perform(get("/invites/{token}/members", token).cookie(host))
        .andExpect(jsonPath("$.joinedTripId").value(TripFixtures.publicId(tripId)));
  }

  @Test
  @DisplayName("이름 입력 조회는 로그인해야 하고 열 수 없는 토큰은 404다")
  void 이름_입력_조회의_오류() throws Exception {
    mvc.perform(get("/invites/{token}/members", token))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    mvc.perform(get("/invites/{token}/members", "nope").cookie(host))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("INVITE_NOT_FOUND"));
  }

  private void expectInviteNotFound(String value) throws Exception {
    mvc.perform(get("/invites/{token}", value))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.message").value("열 수 없는 초대 링크예요. 방장에게 새 링크를 요청하세요."))
        .andExpect(jsonPath("$.code").value("INVITE_NOT_FOUND"));
  }
}
