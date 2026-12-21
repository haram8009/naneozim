package com.naneozim.view;

import static com.naneozim.support.TripFixtures.publicId;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// 공용 짐 응답의 구매 지출(api.md 담당·구매 '홈 (덧붙임)', S21). canDelete는 보는 사람이 등록자나 방장일 때만 true
@IntegrationTest
class PurchaseExpenseSummaryApiTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(1_500_200_000);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  long trip;
  long minji;
  long junho;
  long kakaoHaram;
  long kakaoMinji;
  long kakaoJunho;
  long item;
  long expense;

  @BeforeEach
  void setUp() {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    kakaoHaram = KAKAO_IDS.incrementAndGet();
    kakaoMinji = KAKAO_IDS.incrementAndGet();
    kakaoJunho = KAKAO_IDS.incrementAndGet();
    long haram = fixtures.member(trip, fixtures.user(kakaoHaram), "하람", null);
    minji = fixtures.member(trip, fixtures.user(kakaoMinji), "민지", null);
    junho = fixtures.member(trip, fixtures.user(kakaoJunho), "준호", null);
    jdbc.update("update trip set host_member_id = ? where id = ?", haram, trip);
    // 준호가 가져가고 민지가 산 공용 짐(담당자와 결제자는 따로다, S21)
    item = sharedItem(junho);
    expense =
        jdbc.queryForObject(
            """
            insert into expense (trip_id, title, amount_won, payer_member_id,
                                 registered_by_member_id, item_id, idempotency_key, version,
                                 created_at, updated_at)
            values (?, '멀티탭', 20000, ?, ?, ?, ?, 0, now(), now()) returning id
            """,
            Long.class,
            trip,
            minji,
            minji,
            item,
            UUID.randomUUID());
    sharedItem(null);
  }

  @Test
  @DisplayName("홈의 공용 짐에 구매 지출이 있고, canDelete는 등록자와 방장만 true다")
  void 홈의_구매_지출은_보는_사람_기준이다() throws Exception {
    home(kakaoMinji)
        .andExpect(jsonPath("$.sharedItems[0].purchaseExpense.expenseId").value(expense))
        .andExpect(jsonPath("$.sharedItems[0].purchaseExpense.payerName").value("민지"))
        .andExpect(jsonPath("$.sharedItems[0].purchaseExpense.amountWon").value(20_000))
        .andExpect(jsonPath("$.sharedItems[0].purchaseExpense.canDelete").value(true))
        .andExpect(jsonPath("$.sharedItems[1].purchaseExpense").isEmpty());
    home(kakaoHaram).andExpect(jsonPath("$.sharedItems[0].purchaseExpense.canDelete").value(true));
    home(kakaoJunho).andExpect(jsonPath("$.sharedItems[0].purchaseExpense.canDelete").value(false));
  }

  @Test
  void 다른_멤버의_짐과_내_짐에도_보는_사람_기준으로_채운다() throws Exception {
    mvc.perform(
            get("/trips/{t}/members/{m}/items", publicId(trip), junho)
                .cookie(Sessions.login(mvc, kakaoMinji)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.sharedItems[0].purchaseExpense.canDelete").value(true));
    mvc.perform(get("/trips/{t}/me/items", publicId(trip)).cookie(Sessions.login(mvc, kakaoJunho)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].item.purchaseExpense.payerName").value("민지"))
        .andExpect(jsonPath("$.items[0].item.purchaseExpense.canDelete").value(false));
  }

  @Test
  @DisplayName("NT50 구매 뒤 담당자를 바꿔도 결제자는 그대로이고, 짐을 바꾼 응답에도 구매 지출이 있다")
  void 짐을_바꾼_응답에도_구매_지출이_있다() throws Exception {
    send(
            kakaoJunho,
            patch("/trips/{t}/items/{i}", publicId(trip), item),
            "{\"version\":0,\"quantity\":2}")
        .andExpect(jsonPath("$.purchaseExpense.canDelete").value(false));
    send(
            kakaoJunho,
            post("/trips/{t}/items/{i}/check", publicId(trip), item),
            "{\"checked\":true,\"version\":1}")
        .andExpect(jsonPath("$.purchaseExpense.expenseId").value(expense));
    send(
            kakaoMinji,
            post("/trips/{t}/items/{i}/assignee", publicId(trip), item),
            "{\"assigneeMemberId\":" + minji + ",\"version\":2}")
        .andExpect(jsonPath("$.assigneeMemberId").value(minji))
        .andExpect(jsonPath("$.purchaseExpense.payerName").value("민지"))
        .andExpect(jsonPath("$.purchaseExpense.canDelete").value(true));
    // 409의 latest도 부른 사람 기준이다
    send(
            kakaoJunho,
            patch("/trips/{t}/items/{i}", publicId(trip), item),
            "{\"version\":0,\"quantity\":3}")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.latest.purchaseExpense.canDelete").value(false));
  }

  private long sharedItem(Long assignee) {
    return jdbc.queryForObject(
        """
        insert into item (trip_id, category, name, quantity, weight_estimated, location, checked,
                          needs_purchase, assignee_member_id, version, created_at, updated_at)
        values (?, 'SHARED', '멀티탭', 1, false, 'CHECKED', false, true, ?, 0, now(), now())
        returning id
        """,
        Long.class,
        trip,
        assignee);
  }

  private ResultActions home(long kakaoUserId) throws Exception {
    return mvc.perform(get("/trips/{t}", publicId(trip)).cookie(Sessions.login(mvc, kakaoUserId)))
        .andExpect(status().isOk());
  }

  private ResultActions send(long kakaoUserId, MockHttpServletRequestBuilder request, String body)
      throws Exception {
    return mvc.perform(
        request
            .cookie(Sessions.login(mvc, kakaoUserId))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }
}
