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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 방 나가기(api.md 방과 멤버, S22, NT82~NT84). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class LeaveTripApiTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(1_800_000_000L);
  private static final LocalDate START = LocalDate.now(ZoneId.of("Asia/Seoul")).plusDays(9);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  Cookie haram;
  long tripId;
  long haramId;
  String token;

  @BeforeEach
  void setUp() throws Exception {
    haram = login();
    String created =
        mvc.perform(
                post("/trips")
                    .cookie(haram)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {"destination":"제주","route":"DOMESTIC","startDate":"%s",
                         "endDate":"%s","hostName":"하람"}
                        """
                            .formatted(START, START.plusDays(2))))
            .andReturn()
            .getResponse()
            .getContentAsString();
    tripId = ((Number) JsonPath.read(created, "$.tripId")).longValue();
    haramId = host();
    token = jdbc.queryForObject("select token from invite where trip_id = ?", String.class, tripId);
  }

  @Test
  @DisplayName("NT82 멤버가 나가면 맡은 공용 짐이 미정이 되고 방장은 그대로이며 다음 요청은 404다")
  void 멤버가_나가면_공용_짐이_미정이_된다() throws Exception {
    Cookie minji = login();
    long minjiId = join(minji, "민지");
    long tent = sharedItem(minjiId);
    mvc.perform(
            post("/trips/{t}/items/{i}/check", tripId, tent)
                .cookie(minji)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"checked\":true,\"version\":" + version(tent) + "}"))
        .andExpect(status().isOk());

    leave(minji, null).andExpect(status().isNoContent());

    assertThat(
            jdbc.queryForObject(
                "select left_at is not null from member where id = ?", Boolean.class, minjiId))
        .isTrue();
    assertThat(jdbc.queryForMap("select assignee_member_id, checked from item where id = ?", tent))
        .containsEntry("assignee_member_id", null)
        .containsEntry("checked", false);
    assertThat(host()).isEqualTo(haramId);
    mvc.perform(get("/trips/{t}", tripId).cookie(minji))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
    leave(minji, null).andExpect(status().isNotFound());
  }

  @Test
  @DisplayName("NT83 방장이 다음 방장을 골라 나가면 그 멤버가, 고르지 않으면 남은 멤버 중 한 명이 방장이 된다")
  void 방장이_나가면_다음_방장이_정해진다() throws Exception {
    long minjiId = join(login(), "민지");
    Cookie junho = login();
    long junhoId = join(junho, "준호");

    leave(haram, minjiId).andExpect(status().isNoContent());
    assertThat(host()).isEqualTo(minjiId);

    Cookie minji = loginAs(minjiId);
    leave(minji, null).andExpect(status().isNoContent());
    assertThat(host()).isEqualTo(junhoId);
  }

  @Test
  @DisplayName("방장이 아닌 멤버가 보낸 다음 방장은 무시한다")
  void 방장이_아니면_다음_방장을_무시한다() throws Exception {
    Cookie minji = login();
    join(minji, "민지");
    long junhoId = join(login(), "준호");

    leave(minji, junhoId).andExpect(status().isNoContent());
    assertThat(host()).isEqualTo(haramId);
  }

  @Test
  @DisplayName("다음 방장이 나가지 않은 다른 멤버가 아니면 400이다")
  void 다음_방장이_방에_없으면_400이다() throws Exception {
    Cookie minji = login();
    long minjiId = join(minji, "민지");
    join(login(), "준호");
    leave(minji, null).andExpect(status().isNoContent());

    for (long other : new long[] {minjiId, 999_999_999L}) {
      leave(haram, other)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
          .andExpect(jsonPath("$.message").value("그 멤버는 이 방에 없어요. 다시 골라 주세요."));
    }
    leave(haram, haramId)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("다른 멤버를 골라 주세요."));
    send(post("/trips/{t}/me/leave", tripId), haram, "{}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    assertThat(host()).isEqualTo(haramId);
  }

  @Test
  @DisplayName("NT84 마지막 멤버가 나가면 방이 닫히고 초대 링크로 참여할 수 없다")
  void 마지막_멤버가_나가면_방이_닫힌다() throws Exception {
    leave(haram, null).andExpect(status().isNoContent());

    assertThat(
            jdbc.queryForMap(
                "select host_member_id, closed_at is not null as closed from trip where id = ?",
                tripId))
        .containsEntry("host_member_id", null)
        .containsEntry("closed", true);
    mvc.perform(get("/invites/{token}", token))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("INVITE_NOT_FOUND"));
  }

  @Test
  @DisplayName("멤버가 아니면 404, 로그인하지 않았으면 401이다")
  void 멤버가_아니면_나갈_수_없다() throws Exception {
    leave(login(), null)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
    mvc.perform(
            post("/trips/{t}/me/leave", tripId)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"nextHostMemberId\":null}"))
        .andExpect(status().isUnauthorized());
  }

  private ResultActions leave(Cookie who, Long nextHost) throws Exception {
    return send(
        post("/trips/{t}/me/leave", tripId), who, "{\"nextHostMemberId\":" + nextHost + "}");
  }

  private ResultActions send(
      org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
      Cookie who,
      String body)
      throws Exception {
    return mvc.perform(
        request.cookie(who).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
  }

  private long join(Cookie who, String name) throws Exception {
    String body =
        send(post("/invites/{token}/join", token), who, "{\"name\":\"" + name + "\"}")
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return ((Number) JsonPath.read(body, "$.memberId")).longValue();
  }

  private long sharedItem(long assignee) throws Exception {
    String body =
        send(
                post("/trips/{t}/items", tripId),
                haram,
                "{\"category\":\"SHARED\",\"name\":\"텐트\",\"assigneeMemberId\":" + assignee + "}")
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return ((Number) JsonPath.read(body, "$.id")).longValue();
  }

  private long version(long itemId) {
    return jdbc.queryForObject("select version from item where id = ?", Long.class, itemId);
  }

  private Long host() {
    return jdbc.queryForObject("select host_member_id from trip where id = ?", Long.class, tripId);
  }

  /** 이 테스트의 로그인은 카카오 ID와 멤버가 1:1이라, 멤버 ID로 그 사람의 카카오 ID를 찾아 다시 로그인한다. */
  private Cookie loginAs(long memberId) throws Exception {
    long kakaoId =
        jdbc.queryForObject(
            "select u.kakao_user_id from member m join app_user u on u.id = m.user_id where m.id = ?",
            Long.class,
            memberId);
    return Sessions.login(mvc, kakaoId);
  }

  private Cookie login() throws Exception {
    return Sessions.login(mvc, KAKAO_IDS.incrementAndGet());
  }
}
