package com.naneozim.item;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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

// 구매 지출이 있는 공용 짐의 '새로 사야 해요' 변경과 삭제 (api.md 담당·구매, S21, NT49, NT51, NT62, NT63)
@IntegrationTest
class PurchaseExpenseGuardApiTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(1_500_100_000);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  long trip;
  long haram;
  long minji;
  long kakaoHaram;
  long kakaoMinji;
  long kakaoJunho;
  long item;

  @BeforeEach
  void setUp() {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    kakaoHaram = KAKAO_IDS.incrementAndGet();
    kakaoMinji = KAKAO_IDS.incrementAndGet();
    kakaoJunho = KAKAO_IDS.incrementAndGet();
    haram = fixtures.member(trip, fixtures.user(kakaoHaram), "하람", null);
    minji = fixtures.member(trip, fixtures.user(kakaoMinji), "민지", null);
    fixtures.member(trip, fixtures.user(kakaoJunho), "준호", null);
    jdbc.update("update trip set host_member_id = ? where id = ?", haram, trip);
    item =
        jdbc.queryForObject(
            """
            insert into item (trip_id, category, name, quantity, weight_estimated, location,
                              checked, needs_purchase, version, created_at, updated_at)
            values (?, 'SHARED', '멀티탭', 1, false, 'CHECKED', false, true, 0, now(), now())
            returning id
            """,
            Long.class,
            trip);
  }

  @Test
  @DisplayName("NT62 구매 지출이 없으면 누구나 '새로 사야 해요'를 바꾼다")
  void 구매_지출이_없으면_누구나_바꾼다() throws Exception {
    patchNeedsPurchase(kakaoJunho, 0, false)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.needsPurchase").value(false));
    patchNeedsPurchase(kakaoMinji, 1, true).andExpect(status().isOk());
  }

  @Test
  @DisplayName("NT63 구매 지출이 있으면 해제를 거부하고, 지출을 지우면 해제할 수 있다")
  void 구매_지출이_있으면_새로_사야_해요를_바꿀_수_없다() throws Exception {
    long expense = purchaseBy(minji);

    patchNeedsPurchase(kakaoJunho, 0, false)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("PURCHASE_EXPENSE_EXISTS"))
        .andExpect(jsonPath("$.message").value("이미 구매 지출이 있어요. 지출을 지우면 바꿀 수 있어요."));
    // 바꾸지 않는 값은 막지 않는다
    patchNeedsPurchase(kakaoJunho, 0, true).andExpect(status().isOk());
    assertThat(count("select count(*) from expense where id = ?", expense)).isEqualTo(1);

    mvc.perform(
            delete("/trips/{t}/expenses/{e}", publicId(trip), expense)
                .cookie(Sessions.login(mvc, kakaoMinji))
                .with(csrf()))
        .andExpect(status().isNoContent());
    // 구매 지출을 지워도 '새로 사야 해요'는 남는다
    assertThat(
            jdbc.queryForObject(
                "select needs_purchase from item where id = ?", Boolean.class, item))
        .isTrue();
    patchNeedsPurchase(kakaoJunho, 0, false)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.needsPurchase").value(false));
  }

  @Test
  @DisplayName("NT49 등록자·방장이 아닌 멤버는 구매 지출이 있는 짐을 지울 수 없다")
  void 등록자와_방장이_아니면_403이다() throws Exception {
    long expense = purchaseBy(minji);

    deleteItem(kakaoJunho)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"))
        .andExpect(jsonPath("$.message").value("구매 지출을 등록한 사람과 방장만 지울 수 있어요."));
    assertThat(count("select count(*) from expense where id = ?", expense)).isEqualTo(1);
    assertThat(count("select count(*) from item where id = ?", item)).isEqualTo(1);
  }

  @Test
  @DisplayName("NT51 등록자가 지우면 짐과 구매 지출이 함께 지워진다")
  void 등록자가_지우면_지출도_함께_지워진다() throws Exception {
    long expense = purchaseBy(minji);

    deleteItem(kakaoMinji).andExpect(status().isNoContent());
    assertThat(count("select count(*) from expense where id = ?", expense)).isZero();
    assertThat(count("select count(*) from expense_share where expense_id = ?", expense)).isZero();
    assertThat(count("select count(*) from item where id = ?", item)).isZero();
  }

  @Test
  @DisplayName("NT51 방장은 남이 등록한 구매 지출이 있는 짐도 지운다")
  void 방장이_지우면_지출도_함께_지워진다() throws Exception {
    long expense = purchaseBy(minji);

    deleteItem(kakaoHaram).andExpect(status().isNoContent());
    assertThat(count("select count(*) from expense where id = ?", expense)).isZero();
    assertThat(count("select count(*) from item where id = ?", item)).isZero();
  }

  /** 구매 지출 등록 API는 다음 PR이라 행을 SQL로 넣는다. */
  private long purchaseBy(long registeredBy) {
    long expense =
        jdbc.queryForObject(
            """
            insert into expense (trip_id, title, amount_won, payer_member_id,
                                 registered_by_member_id, item_id, idempotency_key, version,
                                 created_at, updated_at)
            values (?, '멀티탭', 20000, ?, ?, ?, ?, 0, now(), now()) returning id
            """,
            Long.class,
            trip,
            registeredBy,
            registeredBy,
            item,
            UUID.randomUUID());
    jdbc.update(
        "insert into expense_share (expense_id, member_id, trip_id) values (?, ?, ?)",
        expense,
        registeredBy,
        trip);
    return expense;
  }

  private ResultActions patchNeedsPurchase(long kakaoUserId, long version, boolean value)
      throws Exception {
    return mvc.perform(
        patch("/trips/{t}/items/{i}", publicId(trip), item)
            .cookie(Sessions.login(mvc, kakaoUserId))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"version\":" + version + ",\"needsPurchase\":" + value + "}"));
  }

  private ResultActions deleteItem(long kakaoUserId) throws Exception {
    return mvc.perform(
        delete("/trips/{t}/items/{i}", publicId(trip), item)
            .cookie(Sessions.login(mvc, kakaoUserId))
            .with(csrf()));
  }

  private long count(String sql, long id) {
    return jdbc.queryForObject(sql, Long.class, id);
  }
}
