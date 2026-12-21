package com.naneozim.item;

import static com.naneozim.item.SharedItemAssigneeApiTest.race;
import static com.naneozim.item.SharedItemAssigneeApiTest.result;
import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import com.naneozim.item.application.SharedItems;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 공용 짐 체크 (api.md 담당·구매, S6). 체크와 담당자 정하기를 실제 주소로 보내고, 모든 응답은 계약 검사가 openapi.yaml과 대조한다.
// 홈의 sharedItems·sharedProgress는 홈 연결 작업이 붙이므로 NT32의 개수는 SharedItems로 본다
@IntegrationTest
class SharedItemCheckTest {

  /** 이 테스트만 쓰는 카카오 ID. 사용자는 여행마다 새 멤버로 넣으므로 테스트끼리 같은 사용자를 써도 된다. */
  static final long KAKAO_HARAM = 1_100_000_001L;

  static final long KAKAO_MINJI = 1_100_000_002L;
  static final long KAKAO_JUNHO = 1_100_000_003L;

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired SharedItems sharedItems;

  long trip;
  long haram;
  long minji;
  long junho;
  Map<Long, Cookie> logins;

  /** 체크 결과: 성공이면 code가 "OK"이고 item이 응답, 실패면 code·message·latest. */
  record Outcome(int status, String code, String message, Seen item) {}

  record Seen(Long assigneeMemberId, boolean checked, long version) {}

  @BeforeEach
  void setUp() throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    haram = fixtures.member(trip, fixtures.user(KAKAO_HARAM), "하람", null);
    minji = fixtures.member(trip, fixtures.user(KAKAO_MINJI), "민지", null);
    junho = fixtures.member(trip, fixtures.user(KAKAO_JUNHO), "준호", null);
    logins =
        Map.of(
            haram, Sessions.login(mvc, KAKAO_HARAM),
            minji, Sessions.login(mvc, KAKAO_MINJI),
            junho, Sessions.login(mvc, KAKAO_JUNHO));
  }

  @Test
  void 미정인_공용_짐을_체크하면_체크한_사람이_담당자가_된다() throws Exception {
    long id = sharedItem(null);

    assertThat(check(haram, id, false, 0L)).isEqualTo(ok(null, false, 0));
    assertThat(check(haram, id, true, 0L)).isEqualTo(ok(haram, true, 1));
    assertThat(check(haram, id, false, 1L)).isEqualTo(ok(haram, false, 2));
  }

  @Test
  void 다른_멤버가_가져가는_공용_짐을_체크하면_version_비교_뒤에_403이다() throws Exception {
    long id = sharedItem(minji);

    assertThat(check(haram, id, true, 0L))
        .isEqualTo(new Outcome(403, "FORBIDDEN", "가져가는 사람만 체크할 수 있어요.", null));
    assertThat(check(junho, id, true, 9L))
        .isEqualTo(
            new Outcome(
                409,
                "SHARED_ITEM_ASSIGNEE_CONFLICT",
                "담당자가 민지로 먼저 정해졌어요.",
                new Seen(minji, false, 0)));
  }

  @Test
  void 미정인_짐을_오래된_version으로_체크하면_이름_없는_409와_최신_짐이다() throws Exception {
    long id = sharedItem(null);
    jdbc.update("update item set version = 1 where id = ?", id);

    assertThat(check(haram, id, true, 0L))
        .isEqualTo(
            new Outcome(
                409, "SHARED_ITEM_ASSIGNEE_CONFLICT", "다른 멤버가 먼저 바꿨어요.", new Seen(null, false, 1)));
    assertThat(assignee(id)).isNull();
  }

  @Test
  void 담당자_본인이_오래된_version으로_체크하거나_정하면_이름_없는_409이다() throws Exception {
    long id = sharedItem(haram);
    jdbc.update("update item set version = 1 where id = ?", id);

    assertThat(check(haram, id, true, 0L))
        .isEqualTo(
            new Outcome(
                409,
                "SHARED_ITEM_ASSIGNEE_CONFLICT",
                "다른 멤버가 먼저 바꿨어요.",
                new Seen(haram, false, 1)));
    String assigned =
        result(
            mvc.perform(
                post("/trips/{t}/items/{id}/assignee", publicId(trip), id)
                    .cookie(logins.get(haram))
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"assigneeMemberId\":" + minji + ",\"version\":0}")));
    assertThat(assigned).startsWith("409").contains("\"message\":\"다른 멤버가 먼저 바꿨어요.\"");
  }

  @Test
  void version이_없으면_400이고_남의_개인_짐이나_없는_짐이면_404이다() throws Exception {
    long id = sharedItem(null);
    long others =
        jdbc.queryForObject(
            """
            insert into item (trip_id, category, name, owner_member_id, quantity, weight_estimated,
                              location, visible, checked, version, created_at, updated_at)
            values (?, 'PERSONAL', '부적', ?, 1, false, 'CHECKED', false, false, 0, now(), now())
            returning id
            """,
            Long.class,
            trip,
            minji);

    assertThat(check(haram, id, true, null).code()).isEqualTo("INVALID_INPUT");
    assertThat(check(haram, others, true, 0L).code()).isEqualTo("ITEM_NOT_FOUND");
    assertThat(check(haram, Long.MAX_VALUE, true, 0L).code()).isEqualTo("ITEM_NOT_FOUND");
  }

  @Test
  @DisplayName("NT76 미정인 공용 짐을 두 명이 동시에 체크하면 한 명만 담당자가 된다")
  void 미정인_짐을_동시에_체크하면_한_명만_담당자가_된다() throws Exception {
    for (int round = 0; round < 20; round++) {
      long id = sharedItem(null);

      List<Outcome> outcomes =
          race(List.of(() -> check(haram, id, true, 0L), () -> check(minji, id, true, 0L)));

      assertThat(outcomes)
          .extracting(Outcome::code)
          .containsExactlyInAnyOrder("OK", "SHARED_ITEM_ASSIGNEE_CONFLICT");
      Long winner = assignee(id);
      assertThat(winner).isIn(haram, minji);
      Outcome lost = outcomes.stream().filter(o -> o.status() == 409).findFirst().orElseThrow();
      assertThat(lost.item()).isEqualTo(new Seen(winner, true, 1));
      assertThat(lost.message())
          .isEqualTo("담당자가 " + (winner == haram ? "하람으로" : "민지로") + " 먼저 정해졌어요.");
    }
  }

  @Test
  @DisplayName("NT77 담당자 정하기와 미정인 짐 체크가 동시에 와도 하나만 성공한다")
  void 담당자_정하기와_체크가_동시에_오면_하나만_성공한다() throws Exception {
    for (int round = 0; round < 20; round++) {
      long id = sharedItem(null);

      List<String> codes =
          race(
              List.of(
                  () -> result(assign(id, junho)).substring(0, 3),
                  () -> check(haram, id, true, 0L).code()));

      boolean assigned = codes.contains("200");
      assertThat(codes)
          .containsExactlyInAnyOrder(
              assigned ? "200" : "409", assigned ? "SHARED_ITEM_ASSIGNEE_CONFLICT" : "OK");
      assertThat(assignee(id)).isEqualTo(assigned ? junho : haram);
      assertThat(jdbc.queryForObject("select version from item where id = ?", Long.class, id))
          .isEqualTo(1L);
    }
  }

  @Test
  @DisplayName("NT32 공용 짐 4개 중 3개를 챙기면 3 / 4 챙김이다")
  void 공용_짐_목록과_챙긴_수를_돌려준다() throws Exception {
    List<Long> ids =
        List.of(sharedItem(null), sharedItem(null), sharedItem(minji), sharedItem(null));
    assertThat(check(haram, ids.get(0), true, 0L).code()).isEqualTo("OK");
    assertThat(check(junho, ids.get(1), true, 0L).code()).isEqualTo("OK");
    assertThat(check(minji, ids.get(2), true, 0L).code()).isEqualTo("OK");

    SharedItems.Summary summary = sharedItems.of(trip, haram);

    assertThat(summary.items())
        .extracting(own -> own.item().getId())
        .containsExactlyElementsOf(ids);
    assertThat(summary.checkedCount()).isEqualTo(3);
    assertThat(summary.totalCount()).isEqualTo(4);
  }

  private Outcome check(long member, long id, boolean checked, Long version) throws Exception {
    String body =
        version == null
            ? "{\"checked\":" + checked + "}"
            : "{\"checked\":" + checked + ",\"version\":" + version + "}";
    MockHttpServletResponse response =
        mvc.perform(
                post("/trips/{t}/items/{id}/check", publicId(trip), id)
                    .cookie(logins.get(member))
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
            .andReturn()
            .getResponse();
    DocumentContext json = JsonPath.parse(response.getContentAsString());
    if (response.getStatus() == 200) {
      return new Outcome(200, "OK", null, seen(json, "$"));
    }
    Map<String, Object> error = json.read("$");
    return new Outcome(
        response.getStatus(),
        (String) error.get("code"),
        (String) error.get("message"),
        error.get("latest") == null ? null : seen(json, "$.latest"));
  }

  private static Outcome ok(Long assignee, boolean checked, long version) {
    return new Outcome(200, "OK", null, new Seen(assignee, checked, version));
  }

  private static Seen seen(DocumentContext json, String at) {
    Number assignee = json.read(at + ".assigneeMemberId");
    Number version = json.read(at + ".version");
    return new Seen(
        assignee == null ? null : assignee.longValue(),
        json.read(at + ".checked"),
        version.longValue());
  }

  private ResultActions assign(long id, long assignee) throws Exception {
    return mvc.perform(
        post("/trips/{t}/items/{id}/assignee", publicId(trip), id)
            .cookie(logins.get(minji))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"assigneeMemberId\":" + assignee + ",\"version\":0}"));
  }

  private long sharedItem(Long assignee) {
    return jdbc.queryForObject(
        """
        insert into item (trip_id, category, name, assignee_member_id, quantity, weight_estimated,
                          location, needs_purchase, checked, version, created_at, updated_at)
        values (?, 'SHARED', '멀티탭', ?, 1, false, 'CHECKED', false, false, 0, now(), now())
        returning id
        """,
        Long.class,
        trip,
        assignee);
  }

  private Long assignee(long id) {
    return jdbc.queryForObject("select assignee_member_id from item where id = ?", Long.class, id);
  }
}
