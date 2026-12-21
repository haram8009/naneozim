package com.naneozim.view;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 홈 멤버 카드의 진행률·필수 미체크(S8, #32), 가방 남은 정도(S18, #28), 여행 금액(S11, #36).
// 다른 멤버의 짐 baggage(#28)도 여기서 본다. 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class TripHomeMemberCardsApiTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(1_200_000_000);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  TripFixtures fixtures;
  long trip;
  long haram;
  long minji;
  long kakaoHaram;
  long kakaoMinji;

  @BeforeEach
  void setUp() {
    fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    kakaoHaram = KAKAO_IDS.incrementAndGet();
    kakaoMinji = KAKAO_IDS.incrementAndGet();
    haram = fixtures.member(trip, fixtures.user(kakaoHaram), "하람", null);
    minji = fixtures.member(trip, fixtures.user(kakaoMinji), "민지", null);
  }

  @Test
  @DisplayName("NT35·NT36 홈 멤버 카드에 체크 수와 전체 수, 필수 미체크 여부가 보인다. 짐이 없으면 0/0")
  void 멤버마다_진행률과_필수_미체크() throws Exception {
    personal(minji, true);
    personal(minji, false);
    shared(minji, true);
    shared(haram, false);
    shared(null, true);
    long passport = required("여권");
    requiredState(passport, minji, false);
    requiredState(passport, haram, true);

    home(kakaoHaram)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.members[0].memberId").value(haram))
        // 공용 짐(미체크)·여권(체크)
        .andExpect(jsonPath("$.members[0].progress.checkedCount").value(1))
        .andExpect(jsonPath("$.members[0].progress.totalCount").value(2))
        .andExpect(jsonPath("$.members[0].hasUncheckedRequired").value(false))
        .andExpect(jsonPath("$.members[1].memberId").value(minji))
        // 개인 2(체크 1)·공용 1(체크)·여권(미체크). 담당자 없는 공용 짐은 누구에게도 세지 않는다
        .andExpect(jsonPath("$.members[1].progress.checkedCount").value(2))
        .andExpect(jsonPath("$.members[1].progress.totalCount").value(4))
        .andExpect(jsonPath("$.members[1].hasUncheckedRequired").value(true));

    jdbc.update("update required_item_state set checked = true where member_id = ?", minji);
    home(kakaoMinji)
        .andExpect(jsonPath("$.members[1].progress.checkedCount").value(3))
        .andExpect(jsonPath("$.members[1].hasUncheckedRequired").value(false));
  }

  @Test
  @DisplayName("NT35 짐이 하나도 없는 멤버는 0/0이고 필수 미체크가 없다")
  void 짐이_없으면_0_0() throws Exception {
    home(kakaoHaram)
        .andExpect(jsonPath("$.members[0].progress.checkedCount").value(0))
        .andExpect(jsonPath("$.members[0].progress.totalCount").value(0))
        .andExpect(jsonPath("$.members[0].hasUncheckedRequired").value(false));
  }

  @Test
  @DisplayName("NT59·NT61·NT67·NT60 홈에 가방 남은 정도(넘으면 0). 허용량이 없거나 항공편 없음이거나 둘 다 0이면 null")
  void 멤버마다_가방_남은_정도() throws Exception {
    long jisu = fixtures.member(trip, fixtures.user(KAKAO_IDS.incrementAndGet()), "지수", null);
    long dami = fixtures.member(trip, fixtures.user(KAKAO_IDS.incrementAndGet()), "다미", null);
    long yuna = fixtures.member(trip, fixtures.user(KAKAO_IDS.incrementAndGet()), "유나", null);
    long sora = fixtures.member(trip, fixtures.user(KAKAO_IDS.incrementAndGet()), "소라", null);
    weighed(haram, 3_800, "CHECKED");
    baggage(haram, false, 7_000, 15_000);
    weighed(minji, 700, "CABIN");
    baggage(minji, false, 7_000, 0);
    baggage(dami, true, null, null);
    baggage(yuna, false, 0, 0);
    weighed(sora, 3_800, "CHECKED");
    baggage(sora, false, 7_000, 3_000);

    home(kakaoMinji)
        .andExpect(jsonPath("$.members[0].bagRemainingPercent").value(74))
        .andExpect(jsonPath("$.members[1].bagRemainingPercent").value(90))
        .andExpect(jsonPath("$.members[2].memberId").value(jisu))
        .andExpect(jsonPath("$.members[2].bagRemainingPercent").isEmpty())
        .andExpect(jsonPath("$.members[3].bagRemainingPercent").isEmpty())
        .andExpect(jsonPath("$.members[4].bagRemainingPercent").isEmpty())
        // 위탁 3kg에 위탁 짐 3.8kg이면 음수가 아니라 0
        .andExpect(jsonPath("$.members[5].memberId").value(sora))
        .andExpect(jsonPath("$.members[5].bagRemainingPercent").value(0));
  }

  @Test
  @DisplayName("NT78 다른 멤버의 홈 카드에 무게 합계·가방 무게가 없다")
  void 홈에는_가방_무게와_무게_합계가_없다() throws Exception {
    weighed(haram, 3_456, "CHECKED");
    jdbc.update("insert into member_baggage values (?, false, 7000, 15000, 2345, now())", haram);

    String body = body(home(kakaoMinji));

    assertThat(body).doesNotContain("3456", "2345", "bagWeightG", "TotalG");
  }

  @Test
  @DisplayName("홈의 여행 금액은 그 방에 등록된 지출의 합계다")
  void 여행_금액은_지출_합계다() throws Exception {
    home(kakaoHaram).andExpect(jsonPath("$.tripAmountWon").value(0));
    expense(trip, haram, 30_000);
    expense(trip, minji, 12_500);
    long otherTrip = fixtures.trip();
    long stranger =
        fixtures.member(otherTrip, fixtures.user(KAKAO_IDS.incrementAndGet()), "남", null);
    expense(otherTrip, stranger, 99_999);

    home(kakaoMinji).andExpect(jsonPath("$.tripAmountWon").value(42_500));
  }

  @Test
  void 나간_멤버의_짐과_카드는_홈에_없다() throws Exception {
    long left =
        fixtures.member(
            trip, fixtures.user(KAKAO_IDS.incrementAndGet()), "나감", null, Instant.now());
    personal(left, false);

    home(kakaoHaram).andExpect(jsonPath("$.members.length()").value(2));
  }

  @Test
  @DisplayName("다른 멤버의 짐에 그 멤버의 허용량이 보이고 가방 무게는 없다. 허용량이 없으면 null")
  void 다른_멤버의_짐에_허용량() throws Exception {
    jdbc.update("insert into member_baggage values (?, false, 7000, 15000, 2345, now())", minji);

    String body =
        body(
            memberItems(kakaoHaram, minji)
                .andExpect(jsonPath("$.baggage.noFlight").value(false))
                .andExpect(jsonPath("$.baggage.cabinAllowanceG").value(7_000))
                .andExpect(jsonPath("$.baggage.checkedAllowanceG").value(15_000)));
    assertThat(body).doesNotContain("2345", "bagWeightG");

    memberItems(kakaoMinji, haram).andExpect(jsonPath("$.baggage").isEmpty());

    baggage(haram, true, null, null);
    memberItems(kakaoMinji, haram)
        .andExpect(jsonPath("$.baggage.noFlight").value(true))
        .andExpect(jsonPath("$.baggage.cabinAllowanceG").isEmpty())
        .andExpect(jsonPath("$.baggage.checkedAllowanceG").isEmpty());
  }

  @Test
  @DisplayName("NT32 홈에 방의 공용 짐 전체가 만든 순서로 보이고, 체크와 담당자는 모두에게 같고, 4개 중 3개 챙김이면 3/4")
  void 홈에_공용_짐과_챙긴_수() throws Exception {
    long tent = shared(minji, true);
    long stove = shared(haram, true);
    long tape = shared(null, true);
    long rope = shared(null, false);
    personal(haram, true);

    String byHaram =
        body(
            home(kakaoHaram)
                .andExpect(jsonPath("$.sharedItems.length()").value(4))
                .andExpect(jsonPath("$.sharedItems[0].id").value(tent))
                .andExpect(jsonPath("$.sharedItems[0].category").value("SHARED"))
                .andExpect(jsonPath("$.sharedItems[0].assigneeMemberId").value(minji))
                .andExpect(jsonPath("$.sharedItems[0].checked").value(true))
                .andExpect(jsonPath("$.sharedItems[1].id").value(stove))
                .andExpect(jsonPath("$.sharedItems[2].id").value(tape))
                .andExpect(jsonPath("$.sharedItems[2].assigneeMemberId").isEmpty())
                .andExpect(jsonPath("$.sharedItems[3].id").value(rope))
                .andExpect(jsonPath("$.sharedItems[3].checked").value(false))
                .andExpect(jsonPath("$.sharedItems[3].purchaseExpense").isEmpty())
                .andExpect(jsonPath("$.sharedProgress.checkedCount").value(3))
                .andExpect(jsonPath("$.sharedProgress.totalCount").value(4)));
    String byMinji = body(home(kakaoMinji));

    // 공용 짐 칸은 보는 사람과 관계없이 같다(공용 짐 체크 공개)
    assertThat(sharedPart(byMinji)).isEqualTo(sharedPart(byHaram));
  }

  @Test
  void 다른_방의_공용_짐은_홈에_없다() throws Exception {
    long otherTrip = fixtures.trip();
    jdbc.update(
        """
        insert into item (trip_id, category, name, quantity, weight_estimated, location,
          needs_purchase, checked, version, created_at, updated_at)
        values (?, 'SHARED', '남의공용', 1, false, 'CHECKED', false, true, 0, now(), now())
        """,
        otherTrip);

    home(kakaoHaram)
        .andExpect(jsonPath("$.sharedItems.length()").value(0))
        .andExpect(jsonPath("$.sharedProgress.checkedCount").value(0))
        .andExpect(jsonPath("$.sharedProgress.totalCount").value(0));
  }

  private static String sharedPart(String homeJson) {
    return homeJson.substring(
        homeJson.indexOf("\"sharedItems\""), homeJson.indexOf("\"tripAmountWon\""));
  }

  private void personal(long owner, boolean checked) {
    jdbc.update(
        """
        insert into item (trip_id, category, name, owner_member_id, quantity, weight_g,
          weight_estimated, location, visible, checked, version, created_at, updated_at)
        values (?, 'PERSONAL', '짐', ?, 1, null, false, 'CHECKED', false, ?, 0, now(), now())
        """,
        trip,
        owner,
        checked);
  }

  private void weighed(long owner, int weightG, String location) {
    jdbc.update(
        """
        insert into item (trip_id, category, name, owner_member_id, quantity, weight_g,
          weight_estimated, location, visible, checked, version, created_at, updated_at)
        values (?, 'PERSONAL', '짐', ?, 1, ?, false, ?, false, false, 0, now(), now())
        """,
        trip,
        owner,
        weightG,
        location);
  }

  private long shared(Long assignee, boolean checked) {
    return jdbc.queryForObject(
        """
        insert into item (trip_id, category, name, assignee_member_id, quantity, weight_g,
          weight_estimated, location, needs_purchase, checked, version, created_at, updated_at)
        values (?, 'SHARED', '공용', ?, 1, null, false, 'CHECKED', false, ?, 0, now(), now())
        returning id
        """,
        Long.class,
        trip,
        assignee,
        checked);
  }

  private long required(String name) {
    return jdbc.queryForObject(
        """
        insert into item (trip_id, category, name, version, created_at, updated_at)
        values (?, 'REQUIRED', ?, 0, now(), now()) returning id
        """,
        Long.class,
        trip,
        name);
  }

  private void requiredState(long item, long member, boolean checked) {
    jdbc.update(
        """
        insert into required_item_state (item_id, member_id, trip_id, quantity, weight_g,
          weight_estimated, location, checked, updated_at)
        values (?, ?, ?, 1, null, false, 'CABIN', ?, now())
        """,
        item,
        member,
        trip,
        checked);
  }

  private void baggage(long member, boolean noFlight, Integer cabinG, Integer checkedG) {
    jdbc.update(
        """
        insert into member_baggage (member_id, no_flight, cabin_allowance_g, checked_allowance_g,
          bag_weight_g, updated_at)
        values (?, ?, ?, ?, 0, now())
        """,
        member,
        noFlight,
        cabinG,
        checkedG);
  }

  private void expense(long tripId, long payer, long amountWon) {
    jdbc.update(
        """
        insert into expense (trip_id, title, amount_won, payer_member_id, registered_by_member_id,
          idempotency_key, version, created_at, updated_at)
        values (?, '지출', ?, ?, ?, ?, 0, now(), now())
        """,
        tripId,
        amountWon,
        payer,
        payer,
        UUID.randomUUID());
  }

  private static String body(ResultActions result) throws Exception {
    return result.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
  }

  private ResultActions home(long kakaoUserId) throws Exception {
    return mvc.perform(get("/trips/{t}", publicId(trip)).cookie(Sessions.login(mvc, kakaoUserId)));
  }

  private ResultActions memberItems(long kakaoUserId, long memberId) throws Exception {
    return mvc.perform(
        get("/trips/{t}/members/{m}/items", publicId(trip), memberId)
            .cookie(Sessions.login(mvc, kakaoUserId)));
  }
}
