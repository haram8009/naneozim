package com.naneozim.item;

import static com.naneozim.item.SharedItemAssigneeApiTest.race;
import static com.naneozim.item.SharedItemAssigneeApiTest.result;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.naneozim.common.error.ApiException;
import com.naneozim.item.application.OwnItem;
import com.naneozim.item.application.SharedItemAssigner;
import com.naneozim.item.application.SharedItems;
import com.naneozim.item.domain.SharedItem;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 공용 짐 체크와 공용 짐 목록 (api.md 담당·구매, S6). 체크 주소(checkItem)는 #32가 만들므로 서비스를 직접 부른다.
// 담당자 정하기는 실제 주소로 보낸다
@IntegrationTest
class SharedItemCheckTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired SharedItemAssigner assigner;
  @Autowired SharedItems sharedItems;

  long trip;
  long haram;
  long minji;
  long junho;
  long haramUser;
  long minjiUser;
  long junhoUser;
  Cookie minjiLogin;

  /** 체크 결과: 성공이면 code가 "OK"이고 item이 응답, 실패면 code·message·latest. */
  record Outcome(String code, String message, Seen item) {}

  record Seen(Long assigneeMemberId, boolean checked, long version) {}

  @BeforeEach
  void setUp() throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    long kakao = 80_000 + trip * 10 + 1;
    haramUser = fixtures.user(kakao);
    minjiUser = fixtures.user(kakao + 1);
    junhoUser = fixtures.user(kakao + 2);
    haram = fixtures.member(trip, haramUser, "하람", null);
    minji = fixtures.member(trip, minjiUser, "민지", null);
    junho = fixtures.member(trip, junhoUser, "준호", null);
    minjiLogin = Sessions.login(mvc, kakao + 1);
  }

  @Test
  void 미정인_공용_짐을_체크하면_체크한_사람이_담당자가_된다() {
    long id = sharedItem(null);

    assertThat(check(haramUser, id, false, 0L).item()).isEqualTo(new Seen(null, false, 0));
    assertThat(check(haramUser, id, true, 0L).item()).isEqualTo(new Seen(haram, true, 1));
    assertThat(check(haramUser, id, false, 1L).item()).isEqualTo(new Seen(haram, false, 2));
  }

  @Test
  void 다른_멤버가_가져가는_공용_짐을_체크하면_version_비교_뒤에_403이다() {
    long id = sharedItem(minji);

    assertThat(check(haramUser, id, true, 0L))
        .isEqualTo(new Outcome("FORBIDDEN", "가져가는 사람만 체크할 수 있어요.", null));
    assertThat(check(junhoUser, id, true, 9L))
        .isEqualTo(
            new Outcome(
                "SHARED_ITEM_ASSIGNEE_CONFLICT", "담당자가 민지로 먼저 정해졌어요.", new Seen(minji, false, 0)));
  }

  @Test
  void version이_없으면_400이고_공용_짐이_아니거나_남의_개인_짐이면_404이다() throws Exception {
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

    assertThat(check(haramUser, id, true, null).code()).isEqualTo("INVALID_INPUT");
    assertThat(check(haramUser, others, true, 0L).code()).isEqualTo("ITEM_NOT_FOUND");
    assertThat(check(haramUser, 999_999, true, 0L).code()).isEqualTo("ITEM_NOT_FOUND");
  }

  @Test
  @DisplayName("NT76 미정인 공용 짐을 두 명이 동시에 체크하면 한 명만 담당자가 된다")
  void 미정인_짐을_동시에_체크하면_한_명만_담당자가_된다() throws Exception {
    for (int round = 0; round < 20; round++) {
      long id = sharedItem(null);

      List<String> codes =
          race(
              List.of(
                  () -> check(haramUser, id, true, 0L).code(),
                  () -> check(minjiUser, id, true, 0L).code()));

      assertThat(codes).containsExactlyInAnyOrder("OK", "SHARED_ITEM_ASSIGNEE_CONFLICT");
      assertThat(assignee(id)).isIn(haram, minji);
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
                  () -> check(haramUser, id, true, 0L).code()));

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
  void 공용_짐_목록과_챙긴_수를_돌려준다() {
    List<Long> ids =
        List.of(sharedItem(null), sharedItem(null), sharedItem(null), sharedItem(null));
    for (long id : ids.subList(0, 3)) {
      check(haramUser, id, true, 0L);
    }

    SharedItems.Summary summary = sharedItems.of(trip);

    assertThat(summary.items())
        .extracting(own -> own.item().getId())
        .containsExactlyElementsOf(ids);
    assertThat(summary.checkedCount()).isEqualTo(3);
    assertThat(summary.totalCount()).isEqualTo(4);
  }

  private Outcome check(long userId, long id, boolean checked, Long version) {
    try {
      OwnItem own = assigner.check(trip, userId, id, checked, version, SharedItemCheckTest::seen);
      return new Outcome("OK", null, seen(own));
    } catch (ApiException e) {
      return new Outcome(e.code().name(), e.getMessage(), (Seen) e.latest());
    }
  }

  private static Seen seen(OwnItem own) {
    SharedItem shared = (SharedItem) own.item();
    return new Seen(shared.getAssigneeMemberId(), own.values().checked(), shared.getVersion());
  }

  private ResultActions assign(long id, long assignee) throws Exception {
    return mvc.perform(
        post("/trips/{t}/items/{id}/assignee", trip, id)
            .cookie(minjiLogin)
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
