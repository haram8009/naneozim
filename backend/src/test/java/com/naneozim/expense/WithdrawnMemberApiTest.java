package com.naneozim.expense;

import static com.naneozim.expense.ExpenseCreateApiTest.body;
import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// 탈퇴한 멤버의 이름과 번호(#469, docs/plan/withdrawal.md 5장). 번호 순서를 정하려고 탈퇴한 행은 SQL로 만든다. 탈퇴 API는
// WithdrawApiTest가 본다
@IntegrationTest
class WithdrawnMemberApiTest {

  private static final Instant FIRST = Instant.parse("2026-12-10T01:00:00Z");
  private static final Instant SECOND = FIRST.plusSeconds(60);
  private static final Instant THIRD = SECOND.plusSeconds(60);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  TripFixtures fixtures;
  long trip;
  long kakaoBase;
  Cookie haramLogin;
  long haram;
  long minji;
  long junho;

  @BeforeEach
  void setUp() throws Exception {
    fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    kakaoBase = 1_900_000_000L + trip * 10;
    haram = member(1, "하람");
    minji = member(2, "민지");
    junho = member(3, "준호");
    jdbc.update("update trip set host_member_id = ? where id = ?", haram, trip);
    haramLogin = Sessions.login(mvc, kakaoBase + 1);
  }

  @Test
  @DisplayName("NT113 한 명이 탈퇴하면 '탈퇴한 멤버'이고 여행 금액과 정산은 그대로다")
  void 한_명이면_번호가_없고_정산은_그대로다() throws Exception {
    spend("숙소", 90_000, minji, haram, minji, junho);
    spend("택시", 10_000, haram, minji, junho);
    // 다른 방에서 탈퇴한 사람은 세지 않는다
    long other = fixtures.trip();
    fixtures.withdraw(fixtures.member(other, fixtures.user(kakaoBase + 9), "서연", null), FIRST);
    String before = expenses();

    fixtures.withdraw(minji, SECOND);

    String after = expenses();
    assertThat(memberOf(after, minji))
        .containsEntry("name", "탈퇴한 멤버")
        .containsEntry("left", true)
        .containsEntry("withdrawn", true);
    assertThat(memberOf(after, haram))
        .containsEntry("name", "하람")
        .containsEntry("withdrawn", false);
    for (String path : List.of("$.items", "$.tripAmountWon", "$.settlement")) {
      assertThat((Object) JsonPath.read(after, path)).isEqualTo(JsonPath.read(before, path));
    }
    List<Integer> balances = JsonPath.read(after, "$.settlement.members[*].balanceWon");
    assertThat(balances).anyMatch(won -> won != 0);
    assertThat(balances.stream().mapToInt(Integer::intValue).sum()).isZero();
  }

  @Test
  @DisplayName("NT114 둘부터 탈퇴한 순서로 번호를 붙이고, 지출을 지워도 번호는 그대로다")
  void 둘부터_탈퇴한_순서로_번호를_붙인다() throws Exception {
    long seoyeon = member(4, "서연");
    long left = member(5, "지우");
    spend("저녁", 30_000, junho, haram, junho, left);
    long lodging = spend("숙소", 90_000, minji, haram, minji);
    // 참여한 순서와 다르게 탈퇴한다. 서연은 지출이 없어 보이지 않지만 번호는 센다
    fixtures.withdraw(minji, FIRST);
    fixtures.withdraw(seoyeon, SECOND);
    fixtures.withdraw(junho, THIRD);
    jdbc.update("update member set left_at = now() where id = ?", left);

    String all = expenses();
    assertThat(memberOf(all, minji)).containsEntry("name", "탈퇴한 멤버 1");
    assertThat(memberOf(all, junho)).containsEntry("name", "탈퇴한 멤버 3");
    assertThat(memberOf(all, left))
        .containsEntry("name", "지우")
        .containsEntry("left", true)
        .containsEntry("withdrawn", false);
    List<Integer> ids = JsonPath.read(all, "$.members[*].memberId");
    assertThat(ids).doesNotContain((int) seoyeon);

    mvc.perform(
            delete("/trips/{t}/expenses/{id}", publicId(trip), lodging)
                .cookie(haramLogin)
                .with(csrf()))
        .andExpect(status().isNoContent());

    assertThat(memberOf(expenses(), junho)).containsEntry("name", "탈퇴한 멤버 3");
  }

  @Test
  void 늦게_참여한_사람이_먼저_탈퇴하면_1번이고_같은_때면_멤버_순서다() throws Exception {
    long seoyeon = member(4, "서연");
    spend("숙소", 90_000, minji, haram, minji, junho, seoyeon);
    fixtures.withdraw(seoyeon, SECOND);
    fixtures.withdraw(junho, SECOND);
    fixtures.withdraw(minji, THIRD);

    String all = expenses();
    assertThat(memberOf(all, junho)).containsEntry("name", "탈퇴한 멤버 1");
    assertThat(memberOf(all, seoyeon)).containsEntry("name", "탈퇴한 멤버 2");
    assertThat(memberOf(all, minji)).containsEntry("name", "탈퇴한 멤버 3");
  }

  @Test
  void 구매_지출의_산_사람도_경비와_같은_이름이다() throws Exception {
    long cooler = purchase("아이스박스", minji);
    long stove = purchase("버너", haram);
    fixtures.withdraw(junho, FIRST);
    fixtures.withdraw(minji, SECOND);

    String home =
        mvc.perform(get("/trips/{t}", publicId(trip)).cookie(haramLogin))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(purchaseOf(home, cooler))
        .containsEntry("payerName", "탈퇴한 멤버 2")
        .containsEntry("payerLeft", true)
        .containsEntry("payerWithdrawn", true);
    assertThat(purchaseOf(home, stove))
        .containsEntry("payerName", "하람")
        .containsEntry("payerWithdrawn", false);
    assertThat(memberOf(expenses(), minji)).containsEntry("name", "탈퇴한 멤버 2");

    // 짐을 고친 응답은 지출 행을 잠그며 읽는다
    long version = jdbc.queryForObject("select version from item where id = ?", Long.class, cooler);
    mvc.perform(
            patch("/trips/{t}/items/{i}", publicId(trip), cooler)
                .cookie(haramLogin)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"큰 아이스박스\",\"version\":" + version + "}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.purchaseExpense.payerName").value("탈퇴한 멤버 2"))
        .andExpect(jsonPath("$.purchaseExpense.payerWithdrawn").value(true));
  }

  private long member(int offset, String name) {
    return fixtures.member(trip, fixtures.user(kakaoBase + offset), name, null);
  }

  private long spend(String title, long amount, long payer, long... shares) throws Exception {
    return idOf(post("/trips/{t}/expenses", publicId(trip)), body(title, amount, payer, shares));
  }

  private long purchase(String name, long payer) throws Exception {
    long item =
        idOf(
            post("/trips/{t}/items", publicId(trip)),
            "{\"category\":\"SHARED\",\"name\":\"" + name + "\",\"needsPurchase\":true}");
    long version = jdbc.queryForObject("select version from item where id = ?", Long.class, item);
    idOf(
        post("/trips/{t}/expenses", publicId(trip)),
        """
        {"title":"%s","amountWon":30000,"payerMemberId":%d,"shareMemberIds":[%d],
         "itemId":%d,"itemVersion":%d}
        """
            .formatted(name, payer, haram, item, version));
    return item;
  }

  private long idOf(MockHttpServletRequestBuilder request, String body) throws Exception {
    String response =
        mvc.perform(
                request
                    .cookie(haramLogin)
                    .with(csrf())
                    .header("Idempotency-Key", UUID.randomUUID().toString())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return ((Number) JsonPath.read(response, "$.id")).longValue();
  }

  private String expenses() throws Exception {
    return mvc.perform(get("/trips/{t}/expenses", publicId(trip)).cookie(haramLogin))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  private static Map<String, Object> memberOf(String json, long memberId) {
    List<Map<String, Object>> found =
        JsonPath.read(json, "$.members[?(@.memberId == %d)]".formatted(memberId));
    assertThat(found).hasSize(1);
    return found.getFirst();
  }

  private static Map<String, Object> purchaseOf(String home, long itemId) {
    List<Map<String, Object>> found =
        JsonPath.read(home, "$.sharedItems[?(@.id == %d)].purchaseExpense".formatted(itemId));
    assertThat(found).hasSize(1);
    return found.getFirst();
  }
}
