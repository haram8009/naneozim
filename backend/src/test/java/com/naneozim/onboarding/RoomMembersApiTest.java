package com.naneozim.onboarding;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// 이름 고치기·내보내기(S4), 다시 참여와 나간 멤버 표시(S22). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class RoomMembersApiTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(1_800_100_000L);
  private static final LocalDate START = LocalDate.now(ZoneId.of("Asia/Seoul")).plusDays(9);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  Cookie haram;
  long tripId;
  long haramId;
  Cookie minji;
  long minjiId;
  long junhoId;

  @BeforeEach
  void setUp() throws Exception {
    haram = login();
    String created =
        send(
                post("/trips"),
                haram,
                """
                {"destination":"제주","route":"DOMESTIC","startDate":"%s",
                 "endDate":"%s","hostName":"하람"}
                """
                    .formatted(START, START.plusDays(2)))
            .andReturn()
            .getResponse()
            .getContentAsString();
    tripId = TripFixtures.adopt(jdbc, JsonPath.read(created, "$.tripId"));
    haramId =
        jdbc.queryForObject("select host_member_id from trip where id = ?", Long.class, tripId);
    minji = login();
    minjiId = join(minji, "민지");
    junhoId = join(login(), "준호");
  }

  @Test
  @DisplayName("NT88 멤버는 자기 이름을, 방장은 모든 멤버의 이름을 고친다")
  void 이름을_고친다() throws Exception {
    rename(minji, minjiId, " 민지2 ")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.memberId").value(minjiId))
        .andExpect(jsonPath("$.name").value("민지2"));
    rename(haram, junhoId, "준호짱").andExpect(status().isOk());
    // 지금 이름 그대로면 겹치는 이름으로 보지 않는다
    rename(haram, junhoId, "준호짱").andExpect(status().isOk());
    assertThat(names()).containsExactly("하람", "민지2", "준호짱");

    rename(minji, junhoId, "준호")
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.message").value("다른 멤버 이름은 방장만 고칠 수 있어요."));
    rename(minji, minjiId, "하람")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("MEMBER_NAME_DUPLICATE"));
    for (String name : new String[] {"", "  ", "가".repeat(11)}) {
      rename(minji, minjiId, name)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.message").value("이름은 1~10자로 써 주세요."));
    }
    send(patch("/trips/{t}/members/{m}", publicId(tripId), minjiId), minji, "{}")
        .andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("방에 없는 멤버의 이름은 404 NOT_FOUND, 비멤버는 404 TRIP_NOT_FOUND, 비로그인은 401이다")
  void 방에_없는_멤버의_이름은_고칠_수_없다() throws Exception {
    leave(minji);
    for (long other : new long[] {minjiId, 999_999_999L}) {
      rename(haram, other, "새이름")
          .andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }
    rename(login(), haramId, "새이름")
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
    mvc.perform(
            patch("/trips/{t}/members/{m}", publicId(tripId), haramId)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"새이름\"}"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  @DisplayName("NT89 방장이 멤버를 내보내면 공용 짐이 미정이 되고 이전 초대 링크로는 참여할 수 없다")
  void 멤버를_내보낸다() throws Exception {
    long tent = sharedItem(minjiId, false);
    String oldToken = inviteToken();

    remove(haram, minjiId).andExpect(status().isNoContent());

    assertThat(
            jdbc.queryForObject(
                "select assignee_member_id from item where id = ?", Long.class, tent))
        .isNull();
    mvc.perform(get("/trips/{t}", publicId(tripId)).cookie(minji))
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
    mvc.perform(get("/invites/{token}", oldToken))
        .andExpect(jsonPath("$.code").value("INVITE_NOT_FOUND"));
    String newToken = inviteToken();
    assertThat(newToken).isNotEqualTo(oldToken);
    mvc.perform(get("/invites/{token}", newToken)).andExpect(status().isOk());

    remove(haram, minjiId)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
  }

  @Test
  @DisplayName("방장이 아니면 403, 자기 자신은 400, 없는 멤버는 404로 내보낼 수 없다")
  void 내보내기_오류() throws Exception {
    remove(minji, junhoId)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.message").value("방장만 할 수 있어요."));
    remove(haram, haramId)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("나를 내보낼 수는 없어요. 방 나가기를 써 주세요."));
    remove(haram, 999_999_999L)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    remove(login(), junhoId)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
    mvc.perform(delete("/trips/{t}/members/{m}", publicId(tripId), junhoId).with(csrf()))
        .andExpect(status().isUnauthorized());
    assertThat(names()).containsExactly("하람", "민지", "준호");
  }

  @Test
  @DisplayName("NT90 나갔다 다시 참여하면 짐과 체크가 이어지고 확정·방장·공용 짐은 돌아오지 않는다")
  void 다시_참여하면_짐이_이어진다() throws Exception {
    // 참여한 뒤 처음 개인 짐을 고른다(AI·T)
    long underwear =
        jdbc.queryForObject("select id from catalog_item where name = '속옷'", Long.class);
    send(
            post("/trips/{t}/me/initial-items", publicId(tripId)),
            minji,
            "{\"catalogItemIds\":[" + underwear + "]}")
        .andExpect(status().isNoContent());
    long personal = firstPersonalItem(minjiId);
    send(
            post("/trips/{t}/items/{i}/check", publicId(tripId), personal),
            minji,
            "{\"checked\":true}")
        .andExpect(status().isOk());
    long tent = sharedItem(minjiId, false);
    send(put("/trips/{t}/host", publicId(tripId)), haram, "{\"memberId\":" + minjiId + "}")
        .andExpect(status().isNoContent());
    jdbc.update("update member set confirmed_at = now() where id = ?", minjiId);
    send(
            post("/trips/{t}/me/leave", publicId(tripId)),
            minji,
            "{\"nextHostMemberId\":" + haramId + "}")
        .andExpect(status().isNoContent());
    String body =
        send(
                post("/trips/{t}/items", publicId(tripId)),
                haram,
                "{\"category\":\"REQUIRED\",\"name\":\"여권\"}")
            .andReturn()
            .getResponse()
            .getContentAsString();
    long passport = ((Number) JsonPath.read(body, "$.id")).longValue();

    assertThat(join(minji, "민지")).isEqualTo(minjiId);

    assertThat(jdbc.queryForMap("select confirmed_at, left_at from member where id = ?", minjiId))
        .containsEntry("confirmed_at", null)
        .containsEntry("left_at", null);
    assertThat(
            jdbc.queryForObject("select host_member_id from trip where id = ?", Long.class, tripId))
        .isEqualTo(haramId);
    assertThat(
            jdbc.queryForObject(
                "select assignee_member_id from item where id = ?", Long.class, tent))
        .isNull();
    assertThat(
            jdbc.queryForObject("select checked from item where id = ?", Boolean.class, personal))
        .isTrue();
    assertThat(
            jdbc.queryForObject(
                "select checked from required_item_state where item_id = ? and member_id = ?",
                Boolean.class,
                passport,
                minjiId))
        .isFalse();
  }

  @Test
  @DisplayName("NT91 나간 멤버는 홈 멤버에서 빠지고, 경비 members와 구매 지출 payerLeft에 나감으로 남는다")
  void 나간_멤버는_나감으로_표시된다() throws Exception {
    long cooler = sharedItem(null, true);
    buy(minji, cooler).andExpect(status().isCreated());
    leave(minji);
    // 지출에 나오지 않는 나간 멤버는 경비 members에서도 빠진다
    remove(haram, junhoId).andExpect(status().isNoContent());

    mvc.perform(get("/trips/{t}", publicId(tripId)).cookie(haram))
        .andExpect(jsonPath("$.members[*].memberId", Matchers.not(Matchers.hasItem((int) minjiId))))
        .andExpect(jsonPath("$.members.length()").value(1));
    mvc.perform(get("/trips/{t}/expenses", publicId(tripId)).cookie(haram))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.members.length()").value(3))
        .andExpect(jsonPath("$.members[?(@.memberId == %d)].left".formatted(minjiId)).value(true))
        .andExpect(jsonPath("$.members[?(@.memberId == %d)].name".formatted(minjiId)).value("민지"))
        .andExpect(jsonPath("$.members[?(@.memberId == %d)].left".formatted(haramId)).value(false));
    mvc.perform(get("/trips/{t}", publicId(tripId)).cookie(haram))
        .andExpect(
            jsonPath("$.sharedItems[?(@.id == %d)].purchaseExpense.payerLeft".formatted(cooler))
                .value(true));
  }

  @Test
  @DisplayName("NT92 내보내기와 그 멤버를 담당자로 정하기가 겹쳐도 내보낸 멤버는 담당자가 아니다")
  void 내보내기와_담당자_정하기가_겹쳐도_담당자가_아니다() throws Exception {
    for (int round = 0; round < 20; round++) {
      setUp();
      long tent = sharedItem(null, false);
      long version = jdbc.queryForObject("select version from item where id = ?", Long.class, tent);
      java.util.List<Integer> statuses =
          com.naneozim.support.Concurrent.atOnce(
              java.util.List.<java.util.concurrent.Callable<Integer>>of(
                  () ->
                      send(
                              post("/trips/{t}/items/{i}/assignee", publicId(tripId), tent),
                              minji,
                              "{\"assigneeMemberId\":%d,\"version\":%d}"
                                  .formatted(minjiId, version))
                          .andReturn()
                          .getResponse()
                          .getStatus(),
                  () -> remove(haram, minjiId).andReturn().getResponse().getStatus()));
      assertThat(statuses).doesNotContain(500);
      assertThat(
              jdbc.queryForObject(
                  "select assignee_member_id from item where id = ?", Long.class, tent))
          .isNull();
    }
  }

  private ResultActions rename(Cookie who, long memberId, String name) throws Exception {
    return send(
        patch("/trips/{t}/members/{m}", publicId(tripId), memberId),
        who,
        "{\"name\":\"" + name + "\"}");
  }

  private ResultActions remove(Cookie who, long memberId) throws Exception {
    return mvc.perform(
        delete("/trips/{t}/members/{m}", publicId(tripId), memberId).cookie(who).with(csrf()));
  }

  private void leave(Cookie who) throws Exception {
    send(post("/trips/{t}/me/leave", publicId(tripId)), who, "{\"nextHostMemberId\":null}")
        .andExpect(status().isNoContent());
  }

  private ResultActions buy(Cookie who, long itemId) throws Exception {
    long version = jdbc.queryForObject("select version from item where id = ?", Long.class, itemId);
    return mvc.perform(
        post("/trips/{t}/expenses", publicId(tripId))
            .cookie(who)
            .with(csrf())
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                """
                {"title":"아이스박스","amountWon":30000,"payerMemberId":%d,
                 "shareMemberIds":[%d,%d,%d],"itemId":%d,"itemVersion":%d}
                """
                    .formatted(minjiId, haramId, minjiId, junhoId, itemId, version)));
  }

  private long sharedItem(Long assignee, boolean needsPurchase) throws Exception {
    String body =
        send(
                post("/trips/{t}/items", publicId(tripId)),
                haram,
                "{\"category\":\"SHARED\",\"name\":\"텐트\",\"needsPurchase\":"
                    + needsPurchase
                    + (assignee == null ? "" : ",\"assigneeMemberId\":" + assignee)
                    + "}")
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return ((Number) JsonPath.read(body, "$.id")).longValue();
  }

  private long firstPersonalItem(long memberId) {
    return jdbc.queryForObject(
        "select min(id) from item where owner_member_id = ? and category = 'PERSONAL'",
        Long.class,
        memberId);
  }

  private String inviteToken() {
    return jdbc.queryForObject(
        "select token from invite where trip_id = ? and revoked_at is null", String.class, tripId);
  }

  private java.util.List<String> names() {
    return jdbc.queryForList(
        "select name from member where trip_id = ? and left_at is null order by joined_at, id",
        String.class,
        tripId);
  }

  private long join(Cookie who, String name) throws Exception {
    String body =
        send(post("/invites/{token}/join", inviteToken()), who, "{\"name\":\"" + name + "\"}")
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return ((Number) JsonPath.read(body, "$.memberId")).longValue();
  }

  private ResultActions send(MockHttpServletRequestBuilder request, Cookie who, String body)
      throws Exception {
    return mvc.perform(
        request.cookie(who).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
  }

  private Cookie login() throws Exception {
    return Sessions.login(mvc, KAKAO_IDS.incrementAndGet());
  }
}
