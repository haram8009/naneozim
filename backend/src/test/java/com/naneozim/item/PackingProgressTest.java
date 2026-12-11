package com.naneozim.item;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.item.application.PackingProgress;
import com.naneozim.item.application.PackingProgress.MemberProgress;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.TripFixtures;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

// 멤버별 진행률과 필수 미체크(S8, NT35, NT36). 홈 members[]에 붙이는 것은 #22와 늦게 들어가는 쪽이 한다
@IntegrationTest
class PackingProgressTest {

  @Autowired PackingProgress progress;
  @Autowired JdbcTemplate jdbc;

  long trip;
  long haram;
  long minji;
  long junho;

  @BeforeEach
  void setUp() {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    long base = 80_000 + trip * 10;
    haram = fixtures.member(trip, fixtures.user(base + 1), "하람", null);
    minji = fixtures.member(trip, fixtures.user(base + 2), "민지", null);
    junho = fixtures.member(trip, fixtures.user(base + 3), "준호", null);
  }

  @Test
  @DisplayName("NT35 분모는 내 개인·필수·가져가는 공용 짐이고, 짐이 없으면 0/0이다")
  void 분모는_내_개인_필수_가져가는_공용_짐이다() {
    personal(haram, true);
    personal(haram, false);
    shared(haram, true);
    shared(null, false);
    shared(minji, false);
    long passport = required();
    state(passport, haram, true);
    state(passport, minji, false);

    Map<Long, MemberProgress> all = progress.forTrip(trip);

    assertThat(all.get(haram)).isEqualTo(new MemberProgress(3, 4, false));
    assertThat(all.get(minji)).isEqualTo(new MemberProgress(0, 2, true));
    assertThat(all.get(junho)).isEqualTo(new MemberProgress(0, 0, false));
  }

  @Test
  @DisplayName("NT36 필수 짐을 하나라도 안 챙기면 필수 미체크이고, 체크하면 사라진다")
  void 필수_미체크는_체크하면_사라진다() {
    long passport = required();
    state(passport, haram, false);

    assertThat(progress.forTrip(trip).get(haram).hasUncheckedRequired()).isTrue();
    jdbc.update("update required_item_state set checked = true where item_id = ?", passport);
    assertThat(progress.forTrip(trip).get(haram).hasUncheckedRequired()).isFalse();
  }

  @Test
  void 나간_멤버는_빠진다() {
    TripFixtures fixtures = new TripFixtures(jdbc);
    fixtures.member(trip, fixtures.user(80_000 + trip * 10 + 4), "수아", null, Instant.now());

    assertThat(progress.forTrip(trip)).containsOnlyKeys(haram, minji, junho);
  }

  private void personal(long owner, boolean checked) {
    jdbc.update(
        """
        insert into item (trip_id, category, name, owner_member_id, quantity, weight_estimated,
                          location, visible, checked, version, created_at, updated_at)
        values (?, 'PERSONAL', '개인', ?, 1, false, 'CHECKED', false, ?, 0, now(), now())
        """,
        trip,
        owner,
        checked);
  }

  private void shared(Long assignee, boolean checked) {
    jdbc.update(
        """
        insert into item (trip_id, category, name, assignee_member_id, quantity, weight_estimated,
                          location, needs_purchase, checked, version, created_at, updated_at)
        values (?, 'SHARED', '공용', ?, 1, false, 'CHECKED', false, ?, 0, now(), now())
        """,
        trip,
        assignee,
        checked);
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

  private void state(long itemId, long member, boolean checked) {
    jdbc.update(
        """
        insert into required_item_state (item_id, member_id, trip_id, quantity, weight_estimated,
                                         location, checked, updated_at)
        values (?, ?, ?, 1, false, 'CHECKED', ?, now())
        """,
        itemId,
        member,
        trip,
        checked);
  }
}
