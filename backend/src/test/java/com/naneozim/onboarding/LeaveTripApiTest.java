package com.naneozim.onboarding;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 방 나가기와 방장 넘기기(api.md 방과 멤버, S22, NT82~NT87). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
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
    tripId = TripFixtures.adopt(jdbc, JsonPath.read(created, "$.tripId"));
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
            post("/trips/{t}/items/{i}/check", publicId(tripId), tent)
                .cookie(minji)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"checked\":true,\"version\":" + version(tent) + "}"))
        .andExpect(status().isOk());
    long before = version(tent);

    // 방장이 아니면 다음 방장은 방에 없는 멤버여도 무시한다
    leave(minji, 999_999_999L).andExpect(status().isNoContent());

    assertThat(
            jdbc.queryForObject(
                "select left_at is not null from member where id = ?", Boolean.class, minjiId))
        .isTrue();
    assertThat(jdbc.queryForMap("select assignee_member_id, checked from item where id = ?", tent))
        .containsEntry("assignee_member_id", null)
        .containsEntry("checked", false);
    assertThat(version(tent)).isGreaterThan(before);
    assertThat(host()).isEqualTo(haramId);
    mvc.perform(get("/trips/{t}", publicId(tripId)).cookie(minji))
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
    send(post("/trips/{t}/me/leave", publicId(tripId)), haram, "{}")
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
            post("/trips/{t}/me/leave", publicId(tripId))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"nextHostMemberId\":null}"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  @DisplayName("NT85 방장을 넘기면 받은 멤버가 방장이 되고 보낸 사람은 일반 멤버가 된다")
  void 방장을_넘긴다() throws Exception {
    Cookie minji = login();
    long minjiId = join(minji, "민지");

    transfer(haram, minjiId).andExpect(status().isNoContent());
    assertThat(host()).isEqualTo(minjiId);

    transfer(haram, minjiId)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"))
        .andExpect(jsonPath("$.message").value("방장만 할 수 있어요."));
  }

  @Test
  @DisplayName("자기 자신이나 나간 멤버, 다른 방 멤버에게는 방장을 넘길 수 없다")
  void 방에_없는_멤버에게는_넘길_수_없다() throws Exception {
    Cookie minji = login();
    long minjiId = join(minji, "민지");
    leave(minji, null).andExpect(status().isNoContent());

    transfer(haram, haramId)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("다른 멤버를 골라 주세요."));
    for (long other : new long[] {minjiId, 999_999_999L}) {
      transfer(haram, other)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.message").value("그 멤버는 이 방에 없어요. 다시 골라 주세요."));
    }
    transfer(login(), haramId).andExpect(status().isNotFound());
    send(put("/trips/{t}/host", publicId(tripId)), haram, "{}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    mvc.perform(
            put("/trips/{t}/host", publicId(tripId))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"memberId\":" + haramId + "}"))
        .andExpect(status().isUnauthorized());
    assertThat(host()).isEqualTo(haramId);
  }

  @Test
  @DisplayName("NT86 방장 넘기기와 받을 멤버의 나가기, 방장의 나가기가 겹쳐도 방장은 남은 멤버 한 명이다")
  void 넘기기와_나가기가_겹쳐도_방장은_한_명이다() throws Exception {
    for (int round = 0; round < 10; round++) {
      setUp();
      Cookie minji = login();
      long minjiId = join(minji, "민지");
      Cookie junho = login();
      join(junho, "준호");

      List<Integer> statuses =
          Concurrent.atOnce(
              List.<Callable<Integer>>of(
                  () -> transfer(haram, minjiId).andReturn().getResponse().getStatus(),
                  () -> leave(minji, null).andReturn().getResponse().getStatus(),
                  () -> leave(haram, null).andReturn().getResponse().getStatus()));
      assertThat(statuses).doesNotContain(500);

      Long host = host();
      assertThat(host).isNotNull();
      assertThat(
              jdbc.queryForObject(
                  "select left_at is null from member where id = ? and trip_id = ?",
                  Boolean.class,
                  host,
                  tripId))
          .isTrue();
    }
  }

  @Test
  @DisplayName("NT87 나가기와 담당자를 정하는 요청(정하기, 수정, 만들기, 미정 짐 체크, 넘겨주기)이 겹쳐도 나간 멤버는 담당자가 아니다")
  void 나가기와_담당자_정하기가_겹쳐도_나간_멤버는_담당자가_아니다() throws Exception {
    for (int round = 0; round < 30; round++) {
      setUp();
      Cookie minji = login();
      long minjiId = join(minji, "민지");
      long junhoId = join(login(), "준호");
      long tent = sharedItem(null);
      long stove = sharedItem(null);
      long cooler = sharedItem(null);
      long lamp = sharedItem(minjiId);

      List<Integer> statuses =
          Concurrent.atOnce(
              List.<Callable<Integer>>of(
                  () -> assign(haram, tent, minjiId).andReturn().getResponse().getStatus(),
                  () -> check(minji, stove).andReturn().getResponse().getStatus(),
                  () ->
                      send(
                              patch("/trips/{t}/items/{i}", publicId(tripId), cooler),
                              haram,
                              "{\"assigneeMemberId\":%d,\"version\":%d}"
                                  .formatted(minjiId, version(cooler)))
                          .andReturn()
                          .getResponse()
                          .getStatus(),
                  () ->
                      send(
                              post("/trips/{t}/items", publicId(tripId)),
                              haram,
                              "{\"category\":\"SHARED\",\"name\":\"의자\",\"assigneeMemberId\":"
                                  + minjiId
                                  + "}")
                          .andReturn()
                          .getResponse()
                          .getStatus(),
                  () -> assign(haram, lamp, junhoId).andReturn().getResponse().getStatus(),
                  () -> leave(minji, null).andReturn().getResponse().getStatus()));
      assertThat(statuses).doesNotContain(500);
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from item where trip_id = ? and assignee_member_id = ?",
                  Integer.class,
                  tripId,
                  minjiId))
          .isZero();
      // 나가기 전에 준호에게 넘어간 짐은 나가기가 미정으로 덮지 않는다
      if (statuses.get(4) == 200) {
        assertThat(
                jdbc.queryForObject(
                    "select assignee_member_id from item where id = ?", Long.class, lamp))
            .isEqualTo(junhoId);
      }
    }
  }

  private ResultActions leave(Cookie who, Long nextHost) throws Exception {
    return send(
        post("/trips/{t}/me/leave", publicId(tripId)),
        who,
        "{\"nextHostMemberId\":" + nextHost + "}");
  }

  private ResultActions transfer(Cookie who, long memberId) throws Exception {
    return send(put("/trips/{t}/host", publicId(tripId)), who, "{\"memberId\":" + memberId + "}");
  }

  private ResultActions assign(Cookie who, long itemId, long memberId) throws Exception {
    return send(
        post("/trips/{t}/items/{i}/assignee", publicId(tripId), itemId),
        who,
        "{\"assigneeMemberId\":" + memberId + ",\"version\":" + version(itemId) + "}");
  }

  private ResultActions check(Cookie who, long itemId) throws Exception {
    return send(
        post("/trips/{t}/items/{i}/check", publicId(tripId), itemId),
        who,
        "{\"checked\":true,\"version\":" + version(itemId) + "}");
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

  private long sharedItem(Long assignee) throws Exception {
    String body =
        send(
                post("/trips/{t}/items", publicId(tripId)),
                haram,
                assignee == null
                    ? "{\"category\":\"SHARED\",\"name\":\"텐트\"}"
                    : "{\"category\":\"SHARED\",\"name\":\"텐트\",\"assigneeMemberId\":"
                        + assignee
                        + "}")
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
