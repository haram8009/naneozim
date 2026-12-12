package com.naneozim.carriage;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.carriage.application.BagStatuses;
import com.naneozim.carriage.application.BagStatuses.Allowance;
import com.naneozim.carriage.application.BagStatuses.BagStatus;
import com.naneozim.carriage.application.PackedWeights;
import com.naneozim.carriage.application.PackedWeights.BagTotals;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.TripFixtures;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

// 멤버별 기내·위탁 짐 합계와 가방 남은 정도(S18, S19 계산). 홈·다른 멤버의 짐이 이 값을 쓴다
@IntegrationTest
class BagStatusesTest {

  @Autowired JdbcTemplate jdbc;
  @Autowired PackedWeights weights;
  @Autowired BagStatuses statuses;

  TripFixtures fixtures;
  long trip;
  long haram;
  long minji;

  @BeforeEach
  void setUp() {
    fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    long kakao = 80_000 + trip * 10;
    haram = fixtures.member(trip, fixtures.user(kakao + 1), "하람", null);
    minji = fixtures.member(trip, fixtures.user(kakao + 2), "민지", null);
  }

  @Test
  void 합계는_내_개인_짐_필수_짐_내_값_내가_담당한_공용_짐의_무게_곱하기_수량이다() {
    personal(haram, 500, 2, "CHECKED");
    personal(haram, 300, 1, "CABIN");
    personal(haram, 1_000, 1, "ON_BODY");
    personal(haram, null, 3, "CHECKED");
    personal(minji, 9_000, 1, "CHECKED");
    shared(haram, 700, 1, "CHECKED");
    shared(null, 5_000, 1, "CHECKED");
    shared(minji, 4_000, 1, "CABIN");
    long passport = required();
    requiredState(passport, haram, 200, 2, "CABIN");
    requiredState(passport, minji, 100, 1, "CHECKED");

    assertThat(weights.byMember(trip))
        .containsEntry(haram, new BagTotals(300 + 400, 1_000 + 700))
        .containsEntry(minji, new BagTotals(4_000, 9_000 + 100));
  }

  @Test
  void 합계는_bigint로_세고_int_최댓값에서_자른다() {
    personal(haram, Integer.MAX_VALUE, 2, "CHECKED");
    personal(haram, 1_000_000, 3_000, "CABIN");
    personal(haram, 1_000, 1, "CABIN");

    assertThat(weights.byMember(trip))
        .containsEntry(haram, new BagTotals(Integer.MAX_VALUE, Integer.MAX_VALUE));
  }

  @Test
  void 짐이_없는_멤버는_0이고_나간_멤버와_다른_방은_담지_않는다() {
    long left =
        fixtures.member(
            trip,
            fixtures.user(80_000 + trip * 10 + 3),
            "나감",
            null,
            Instant.parse("2026-12-01T00:00:00Z"));
    long otherTrip = fixtures.trip();
    assertThat(weights.byMember(trip))
        .containsEntry(haram, new BagTotals(0, 0))
        .doesNotContainKey(left)
        .hasSize(2);
    assertThat(weights.byMember(otherTrip)).isEmpty();
  }

  @Test
  @DisplayName("NT59·NT61 멤버마다 허용량과 남은 정도, 허용량이 없으면 둘 다 비어 있다")
  void 멤버별_허용량과_남은_정도() {
    personal(haram, 3_800, 1, "CHECKED");
    baggage(haram, false, 7_000, 15_000, 0);
    personal(minji, 200, 1, "CABIN");
    baggage(minji, false, 7_000, 0, 500);
    long jisu = fixtures.member(trip, fixtures.user(80_000 + trip * 10 + 4), "지수", null);

    assertThat(statuses.byMember(trip))
        .containsEntry(haram, new BagStatus(new Allowance(false, 7_000, 15_000), 74))
        .containsEntry(minji, new BagStatus(new Allowance(false, 7_000, 0), 90))
        .containsEntry(jisu, new BagStatus(null, null));
  }

  private void personal(long owner, Integer weight, int quantity, String location) {
    jdbc.update(
        """
        insert into item (trip_id, category, name, owner_member_id, quantity, weight_g,
          weight_estimated, location, visible, checked, version, created_at, updated_at)
        values (?, 'PERSONAL', '짐', ?, ?, ?, false, ?, false, false, 0, now(), now())
        """,
        trip,
        owner,
        quantity,
        weight,
        location);
  }

  private void shared(Long assignee, int weight, int quantity, String location) {
    jdbc.update(
        """
        insert into item (trip_id, category, name, assignee_member_id, quantity, weight_g,
          weight_estimated, location, needs_purchase, checked, version, created_at, updated_at)
        values (?, 'SHARED', '공용', ?, ?, ?, false, ?, false, false, 0, now(), now())
        """,
        trip,
        assignee,
        quantity,
        weight,
        location);
  }

  private long required() {
    return jdbc.queryForObject(
        """
        insert into item (trip_id, category, name, version, created_at, updated_at)
        values (?, 'REQUIRED', '여권', 0, now(), now()) returning id
        """,
        Long.class,
        trip);
  }

  private void requiredState(long item, long member, int weight, int quantity, String location) {
    jdbc.update(
        """
        insert into required_item_state (item_id, member_id, trip_id, quantity, weight_g,
          weight_estimated, location, updated_at)
        values (?, ?, ?, ?, ?, false, ?, now())
        """,
        item,
        member,
        trip,
        quantity,
        weight,
        location);
  }

  private void baggage(long member, boolean noFlight, Integer cabin, Integer checked, int bag) {
    jdbc.update(
        """
        insert into member_baggage (member_id, no_flight, cabin_allowance_g, checked_allowance_g,
          bag_weight_g, updated_at)
        values (?, ?, ?, ?, ?, now())
        """,
        member,
        noFlight,
        cabin,
        checked,
        bag);
  }
}
