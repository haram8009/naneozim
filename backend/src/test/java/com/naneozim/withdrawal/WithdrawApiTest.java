package com.naneozim.withdrawal;

import static com.naneozim.support.TripFixtures.publicId;
import static com.naneozim.withdrawal.WithdrawalScene.ok;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.auth.infra.KakaoUnlinkException;
import com.naneozim.support.FakeKakaoClient;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.withdrawal.WithdrawalScene.Person;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

// DELETE /me 회원 탈퇴(#470, docs/plan/withdrawal.md). 되돌릴 수 없는 삭제라 지운 것과 남긴 것을 모두 본다
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class WithdrawApiTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired FakeKakaoClient kakao;

  WithdrawalScene scene;
  Person haram;
  Person minji;
  Person junho;

  @BeforeEach
  void setUp() throws Exception {
    kakao.reset();
    scene = new WithdrawalScene(mvc, jdbc);
    haram = scene.person();
    minji = scene.person();
    junho = scene.person();
  }

  @AfterEach
  void resetKakao() {
    kakao.reset();
  }

  @Test
  @DisplayName("NT111 일반 멤버인 방은 나가고, 방장인 방은 남은 한 명이 방장이 되고, 혼자인 방은 닫힌다")
  void 방마다_나가기_규칙을_적용한다() throws Exception {
    long asMember = scene.trip(minji, "민지");
    long haramInFirst = scene.join(haram, asMember, "하람");
    long asHost = scene.trip(haram, "하람");
    long minjiInSecond = scene.join(minji, asHost, "민지");
    long junhoInSecond = scene.join(junho, asHost, "준호");
    long alone = scene.trip(haram, "하람");
    long tent = scene.shared(minji, asMember, "텐트", haramInFirst);
    ok(scene.check(haram, asMember, tent));
    long before = scene.version(tent);

    assertThat(scene.withdraw(haram).getStatus()).isEqualTo(204);

    assertThat(scene.host(asMember)).isEqualTo(scene.memberId(minji, asMember));
    assertThat(jdbc.queryForMap("select assignee_member_id, checked from item where id = ?", tent))
        .containsEntry("assignee_member_id", null)
        .containsEntry("checked", false);
    assertThat(scene.version(tent)).isGreaterThan(before);
    assertThat(scene.host(asHost)).isIn(minjiInSecond, junhoInSecond);
    assertThat(scene.closed(asMember)).isFalse();
    assertThat(scene.closed(asHost)).isFalse();
    assertThat(scene.host(alone)).isNull();
    assertThat(scene.closed(alone)).isTrue();
  }

  @Test
  @DisplayName("NT112 나간 방과 닫힌 방까지 그 사람의 기록은 0건이고 다른 멤버의 기록은 그대로다")
  void 그_사람의_기록만_모든_방에서_지운다() throws Exception {
    long current = scene.trip(haram, "하람");
    long left = scene.trip(haram, "하람");
    long closed = scene.trip(minji, "민지");
    scene.join(junho, current, "준호");
    long[] mine = {
      scene.join(minji, current, "민지"), scene.join(minji, left, "민지"), scene.memberId(minji, closed)
    };
    // 필수 짐은 모두의 값이 생기고 모두의 확정을 풀어 먼저 만든다
    for (long trip : new long[] {current, left, closed}) {
      ok(scene.addItem(minji, trip, "{\"category\":\"REQUIRED\",\"name\":\"여권\"}"));
      ok(scene.addPersonal(minji, trip, "민지 책"));
      ok(scene.saveBaggage(minji, trip));
    }
    for (Person other : List.of(haram, junho)) {
      ok(scene.addPersonal(other, current, "남의 책"));
      ok(scene.saveBaggage(other, current));
      ok(scene.feedback(other));
      ok(scene.saveFavorite(other));
    }
    ok(scene.check(haram, current, requiredItem(current)));
    ok(scene.check(minji, current, requiredItem(current)));
    ok(scene.feedback(minji));
    ok(scene.saveFavorite(minji));
    scene.shared(haram, current, "텐트", scene.memberId(haram, current));
    ok(scene.spend(minji, current, 90_000, mine[0], mine[0], scene.memberId(haram, current)));
    ok(scene.leave(minji, left));
    ok(scene.leave(minji, closed));
    jdbc.update(
        "update member set confirmed_at = now() where id in (?, ?, ?)", mine[0], mine[1], mine[2]);
    List<Object> leftAt = leftAt(mine[1], mine[2]);
    List<Person> others = List.of(haram, junho);
    List<Long> trips = List.of(current, left, closed);
    List<Long> except = List.of(mine[0], mine[1], mine[2]);
    Map<String, String> before = scene.snapshot(others, trips, except);

    assertThat(scene.withdraw(minji).getStatus()).isEqualTo(204);

    assertThat(scene.snapshot(others, trips, except)).isEqualTo(before);
    assertThat(scene.count("app_user where id = ?", minji.userId())).isZero();
    assertThat(scene.count("app_user where kakao_user_id = ?", minji.kakaoId())).isZero();
    assertThat(scene.count("feedback where user_id = ?", minji.userId())).isZero();
    assertThat(scene.count("favorite_item where user_id = ?", minji.userId())).isZero();
    assertThat(sessions(minji)).isZero();
    assertThat(scene.count("member where user_id = ?", minji.userId())).isZero();
    for (long member : mine) {
      assertThat(scene.count("item where owner_member_id = ?", member)).isZero();
      assertThat(scene.count("item where assignee_member_id = ?", member)).isZero();
      assertThat(scene.count("required_item_state where member_id = ?", member)).isZero();
      assertThat(scene.count("member_baggage where member_id = ?", member)).isZero();
      assertThat(scene.count("item_create_request where member_id = ?", member)).isZero();
      assertThat(jdbc.queryForMap("select * from member where id = ?", member))
          .containsEntry("name", "탈퇴한 멤버")
          .containsEntry("user_id", null)
          .containsEntry("confirmed_at", null)
          .containsEntry("last_opened_at", null)
          .containsEntry("initial_items_chosen_at", null)
          .doesNotContainEntry("left_at", null)
          .doesNotContainEntry("withdrawn_at", null);
    }
    // 이미 나간 때는 보관 기간을 세는 데 쓰므로 바꾸지 않는다
    assertThat(leftAt(mine[1], mine[2])).isEqualTo(leftAt);
  }

  @Test
  @DisplayName("NT113 여행 금액, 멤버별 차액, 송금 금액은 그대로이고 차액 합계는 0이다")
  void 정산은_그대로다() throws Exception {
    long trip = scene.trip(haram, "하람");
    long h = scene.memberId(haram, trip);
    long m = scene.join(minji, trip, "민지");
    long j = scene.join(junho, trip, "준호");
    ok(scene.spend(minji, trip, 90_000, m, h, m, j));
    ok(scene.spend(haram, trip, 10_000, h, m, j));
    String before = expenses(haram, trip);

    assertThat(scene.withdraw(minji).getStatus()).isEqualTo(204);

    String after = expenses(haram, trip);
    for (String path : List.of("$.items", "$.tripAmountWon", "$.settlement")) {
      assertThat((Object) JsonPath.read(after, path)).isEqualTo(JsonPath.read(before, path));
    }
    List<Integer> balances = JsonPath.read(after, "$.settlement.members[*].balanceWon");
    assertThat(balances).anyMatch(won -> won != 0);
    assertThat(balances.stream().mapToInt(Integer::intValue).sum()).isZero();
    assertThat(nameOf(after, m)).isEqualTo("탈퇴한 멤버");
  }

  @Test
  @DisplayName("NT114 둘이 탈퇴하면 탈퇴한 순서로 1·2이고, 방장이 지출을 지워도 번호는 그대로다")
  void 탈퇴한_순서로_번호가_붙는다() throws Exception {
    long trip = scene.trip(haram, "하람");
    long h = scene.memberId(haram, trip);
    // 참여한 순서와 반대로 탈퇴한다
    long j = scene.join(junho, trip, "준호");
    long m = scene.join(minji, trip, "민지");
    long lodging = WithdrawalScene.id(scene.spend(minji, trip, 90_000, m, h, m), "$.id");
    long tent = scene.shared(haram, trip, "텐트", j);
    ok(scene.buy(junho, trip, tent, j, h, j));

    assertThat(scene.withdraw(minji).getStatus()).isEqualTo(204);
    assertThat(scene.withdraw(junho).getStatus()).isEqualTo(204);

    assertThat(nameOf(expenses(haram, trip), m)).isEqualTo("탈퇴한 멤버 1");
    assertThat(nameOf(expenses(haram, trip), j)).isEqualTo("탈퇴한 멤버 2");
    ok(scene.send(haram, delete("/trips/{t}/expenses/{e}", publicId(trip), lodging), ""));
    assertThat(nameOf(expenses(haram, trip), j)).isEqualTo("탈퇴한 멤버 2");
    List<String> buyers =
        JsonPath.read(
            ok(scene.get(haram, "/trips/" + publicId(trip))),
            "$.sharedItems[?(@.id == %d)].purchaseExpense.payerName".formatted(tent));
    assertThat(buyers).containsExactly("탈퇴한 멤버 2");
  }

  @Test
  @DisplayName("NT115 카카오 연결을 끊지 못하면 아무것도 바뀌지 않고, 다시 부르면 끝난다")
  void 카카오가_실패하면_아무것도_바뀌지_않는다() throws Exception {
    long trip = fullTrip();
    Map<String, String> before = everything(trip);
    kakao.onUnlink(
        id -> {
          throw new KakaoUnlinkException("status=503 code=null");
        });

    expectFailure(scene.withdraw(minji));

    assertThat(everything(trip)).isEqualTo(before);
    ok(scene.get(minji, "/me"));

    kakao.reset();
    assertThat(scene.withdraw(minji).getStatus()).isEqualTo(204);
    assertThat(scene.count("app_user where id = ?", minji.userId())).isZero();
  }

  @Test
  @DisplayName("NT116 카카오 연결을 끊은 뒤 DB 처리가 실패하면 모두 그대로이고, 다시 부르면 끝난다")
  void DB가_실패하면_모두_취소하고_다시_부르면_끝난다(CapturedOutput output) throws Exception {
    long trip = fullTrip();
    long other = scene.trip(minji, "민지");
    Map<String, String> before =
        scene.snapshot(List.of(haram, minji), List.of(trip, other), List.of());
    // 마지막에 지우는 표에서 막아, 앞의 처리가 모두 취소되는지 본다
    jdbc.execute(
        "create function block_withdrawal() returns trigger language plpgsql as"
            + " $$ begin raise exception 'blocked kakao "
            + minji.kakaoId()
            + "'; end $$");
    jdbc.execute(
        "create trigger block_withdrawal before delete on spring_session for each row"
            + " when (old.principal_name = 'LoginUser[userId="
            + minji.userId()
            + "]') execute function block_withdrawal()");
    try {
      expectFailure(scene.withdraw(minji));
    } finally {
      jdbc.execute("drop trigger block_withdrawal on spring_session");
      jdbc.execute("drop function block_withdrawal()");
    }

    assertThat(kakao.unlinked()).containsExactly(minji.kakaoId());
    assertThat(scene.snapshot(List.of(haram, minji), List.of(trip, other), List.of()))
        .isEqualTo(before);
    assertThat(output)
        .contains("회원 탈퇴 실패")
        .doesNotContain("userId=" + minji.userId())
        .doesNotContain(String.valueOf(minji.kakaoId()));

    assertThat(scene.withdraw(minji).getStatus()).isEqualTo(204);
    assertThat(scene.count("app_user where id = ?", minji.userId())).isZero();
    assertThat(scene.closed(other)).isTrue();
  }

  @Test
  @DisplayName("NT117 두 기기로 로그인하고 한 곳에서 탈퇴하면 다른 기기는 401이다")
  void 모든_기기에서_로그아웃된다() throws Exception {
    Person laptop = scene.login(minji.kakaoId());

    MockHttpServletResponse response = scene.withdraw(minji);

    assertThat(response.getStatus()).isEqualTo(204);
    assertThat(Sessions.lastSetCookieHeader(response, "SESSION"))
        .startsWith("SESSION=;")
        .contains("Max-Age=0");
    for (Person device : List.of(minji, laptop)) {
      assertThat(scene.get(device, "/me").getStatus()).isEqualTo(401);
      assertThat(scene.withdraw(device).getStatus()).isEqualTo(401);
    }
    assertThat(scene.get(haram, "/me").getStatus()).isEqualTo(200);
  }

  @Test
  void 탈퇴하면_CSRF_토큰을_새로_준다() throws Exception {
    Cookie before = xsrf(minji);

    MockHttpServletResponse response =
        mvc.perform(
                delete("/me")
                    .cookie(minji.session(), before)
                    .header("X-XSRF-TOKEN", before.getValue()))
            .andExpect(status().isNoContent())
            .andReturn()
            .getResponse();

    assertThat(Sessions.lastCookie(response, "XSRF-TOKEN").getValue())
        .isNotBlank()
        .isNotEqualTo(before.getValue());
  }

  @Test
  @DisplayName("NT118 다시 로그인하면 방이 없는 새 계정이고, 옛 초대로 들어오면 예전 기록이 없는 새 멤버다")
  void 다시_가입하면_새_계정이다() throws Exception {
    long trip = fullTrip();
    long old = scene.memberId(minji, trip);
    assertThat(scene.withdraw(minji).getStatus()).isEqualTo(204);

    Person again = scene.login(minji.kakaoId());

    assertThat(again.userId()).isNotEqualTo(minji.userId());
    List<Object> trips = JsonPath.read(ok(scene.get(again, "/me/trips")), "$.trips");
    assertThat(trips).isEmpty();
    MockHttpServletResponse joined = scene.joinTrip(again, trip, "민지");
    assertThat(joined.getStatus()).isEqualTo(201);
    long fresh = WithdrawalScene.id(joined, "$.memberId");
    assertThat(fresh).isNotEqualTo(old);
    assertThat(scene.count("item where owner_member_id = ?", fresh)).isZero();
    assertThat(scene.count("member_baggage where member_id = ?", fresh)).isZero();
    assertThat(scene.count("expense where payer_member_id = ?", fresh)).isZero();
    assertThat(nameOf(expenses(haram, trip), old)).isEqualTo("탈퇴한 멤버");
    assertThat(nameOf(expenses(haram, trip), fresh)).isEqualTo("민지");
  }

  @Test
  @DisplayName("NT119 여행방이 없어도 탈퇴할 수 있다")
  void 여행방이_없어도_탈퇴한다() throws Exception {
    assertThat(scene.withdraw(minji).getStatus()).isEqualTo(204);

    assertThat(kakao.unlinked()).containsExactly(minji.kakaoId());
    assertThat(scene.count("app_user where id = ?", minji.userId())).isZero();
    assertThat(sessions(minji)).isZero();
  }

  @Test
  void 계정이_이미_없으면_카카오를_부르지_않고_204다() throws Exception {
    jdbc.update("delete from app_user where id = ?", minji.userId());

    MockHttpServletResponse response = scene.withdraw(minji);

    assertThat(response.getStatus()).isEqualTo(204);
    assertThat(kakao.unlinked()).isEmpty();
    assertThat(sessions(minji)).isZero();
  }

  @Test
  void 로그인하지_않으면_401_CSRF_토큰이_없으면_403이다() throws Exception {
    mvc.perform(delete("/me").with(csrf()))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    mvc.perform(delete("/me").cookie(minji.session()))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));

    assertThat(kakao.unlinked()).isEmpty();
    assertThat(scene.count("app_user where id = ?", minji.userId())).isEqualTo(1);
  }

  @Test
  void 로그에는_내부_계정_번호만_남긴다(CapturedOutput output) throws Exception {
    long trip = scene.trip(haram, "하람");
    scene.join(minji, trip, "로그이름민지");

    assertThat(scene.withdraw(minji).getStatus()).isEqualTo(204);

    // infra/README.md의 복원 뒤 재삭제가 이 모양으로 찾는다
    assertThat(output.getOut().lines().filter(line -> line.contains("회원 탈퇴")))
        .singleElement()
        .asString()
        .endsWith("회원 탈퇴 userId=" + minji.userId());
    assertThat(output).doesNotContain(String.valueOf(minji.kakaoId())).doesNotContain("로그이름민지");
  }

  /** 민지의 기록이 모든 표에 있는 방. */
  private long fullTrip() throws Exception {
    long trip = scene.trip(haram, "하람");
    long m = scene.join(minji, trip, "민지");
    ok(scene.addItem(minji, trip, "{\"category\":\"REQUIRED\",\"name\":\"여권\"}"));
    ok(scene.addPersonal(minji, trip, "책"));
    ok(scene.saveBaggage(minji, trip));
    ok(scene.feedback(minji));
    scene.shared(haram, trip, "텐트", m);
    ok(scene.spend(minji, trip, 90_000, m, m, scene.memberId(haram, trip)));
    return trip;
  }

  private Map<String, String> everything(long trip) {
    return scene.snapshot(List.of(haram, minji), List.of(trip), List.of());
  }

  private static void expectFailure(MockHttpServletResponse response) throws Exception {
    assertThat(response.getStatus()).isEqualTo(500);
    String body = response.getContentAsString(StandardCharsets.UTF_8);
    assertThat((String) JsonPath.read(body, "$.code")).isEqualTo("INTERNAL_ERROR");
    assertThat((String) JsonPath.read(body, "$.message")).isEqualTo("탈퇴하지 못했어요. 잠시 뒤 다시 시도해 주세요.");
  }

  private long requiredItem(long trip) {
    return jdbc.queryForObject(
        "select id from item where trip_id = ? and category = 'REQUIRED' and name = '여권'",
        Long.class,
        trip);
  }

  private List<Object> leftAt(long... members) {
    return java.util.Arrays.stream(members)
        .mapToObj(
            id -> jdbc.queryForObject("select left_at from member where id = ?", Object.class, id))
        .toList();
  }

  private long sessions(Person who) {
    return scene.count(
        "spring_session where principal_name = ?", "LoginUser[userId=" + who.userId() + "]");
  }

  private String expenses(Person who, long trip) throws Exception {
    return ok(scene.get(who, "/trips/" + publicId(trip) + "/expenses"));
  }

  private static String nameOf(String expenses, long member) {
    List<String> names =
        JsonPath.read(expenses, "$.members[?(@.memberId == %d)].name".formatted(member));
    assertThat(names).hasSize(1);
    return names.getFirst();
  }

  private Cookie xsrf(Person who) throws Exception {
    return Sessions.lastCookie(
        mvc.perform(get("/me").cookie(who.session())).andReturn().getResponse(), "XSRF-TOKEN");
  }
}
