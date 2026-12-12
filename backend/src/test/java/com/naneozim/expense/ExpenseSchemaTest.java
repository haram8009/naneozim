package com.naneozim.expense;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.naneozim.expense.application.ExpenseQuery;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.TripFixtures;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

// 지출 테이블 제약과 여행 금액 (data-model 경비, S11)
@IntegrationTest
class ExpenseSchemaTest {

  @Autowired JdbcTemplate jdbc;
  @Autowired ExpenseQuery query;

  TripFixtures fixtures;
  long trip;
  long haram;

  @BeforeEach
  void setUp() {
    fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    haram = fixtures.member(trip, fixtures.user(60_000 + trip * 10), "하람", null);
  }

  @Test
  void 여행_금액은_그_방_지출의_합계이고_없으면_0이다() {
    assertThat(query.tripAmountWon(trip)).isZero();
    insert(trip, haram, 40_000, UUID.randomUUID());
    insert(trip, haram, 12_000, UUID.randomUUID());
    long other = fixtures.trip();
    long stranger = fixtures.member(other, fixtures.user(60_000 + trip * 10 + 1), "남", null);
    insert(other, stranger, 5_000, UUID.randomUUID());

    assertThat(query.tripAmountWon(trip)).isEqualTo(52_000L);
  }

  @Test
  void 같은_멱등키_다른_방_결제자_범위_밖_금액은_DB가_막는다() {
    UUID key = UUID.randomUUID();
    insert(trip, haram, 1_000, key);
    long other = fixtures.trip();
    long stranger = fixtures.member(other, fixtures.user(60_000 + trip * 10 + 2), "남", null);

    assertThatThrownBy(() -> insert(trip, haram, 1_000, key))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(() -> insert(trip, stranger, 1_000, UUID.randomUUID()))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(() -> insert(trip, haram, 100_000_001, UUID.randomUUID()))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  private void insert(long tripId, long payer, long amount, UUID key) {
    jdbc.update(
        """
        insert into expense (trip_id, title, amount_won, payer_member_id, registered_by_member_id,
                             idempotency_key, version, created_at, updated_at)
        values (?, '저녁', ?, ?, ?, ?, 0, now(), now())
        """,
        tripId,
        amount,
        payer,
        payer,
        key);
  }
}
