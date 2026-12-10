package com.naneozim.item;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.naneozim.support.IntegrationTest;
import com.naneozim.support.TripFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

// item·required_item_state 제약 (data-model 짐, ADR 0006: 분류별 CHECK)
@IntegrationTest
class ItemSchemaTest {

  @Autowired JdbcTemplate jdbc;

  TripFixtures fixtures;
  long trip;
  long member;

  @BeforeEach
  void setUp() {
    fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    member = fixtures.member(trip, fixtures.user(9001 + trip), "하람", null);
  }

  @Test
  void 분류마다_맞는_값이면_들어간다() {
    assertThat(shared(null, 1, "CHECKED")).isPositive();
    assertThat(personal(member, 1, "ON_BODY")).isPositive();
    long required = required();
    jdbc.update(
        """
        insert into required_item_state (item_id, member_id, trip_id, quantity, weight_estimated, location, checked, updated_at)
        values (?, ?, ?, 1, false, 'CHECKED', false, now())
        """,
        required,
        member,
        trip);
  }

  @Test
  void 공용_짐에_주인을_넣으면_거부한다() {
    assertThatThrownBy(() -> shared(member, 1, "CHECKED"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 공용_짐은_몸에_지닐_수_없다() {
    assertThatThrownBy(() -> shared(null, 1, "ON_BODY"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 개인_짐에_주인이_없으면_거부한다() {
    assertThatThrownBy(() -> personal(null, 1, "CHECKED"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 다른_방의_멤버는_개인_짐의_주인이_될_수_없다() {
    long otherTrip = fixtures.trip();
    long stranger = fixtures.member(otherTrip, fixtures.user(9500 + otherTrip), "민지", null);

    assertThatThrownBy(() -> personal(stranger, 1, "CHECKED"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 다른_방의_멤버는_공용_짐의_담당자가_될_수_없다() {
    long otherTrip = fixtures.trip();
    long stranger = fixtures.member(otherTrip, fixtures.user(9700 + otherTrip), "민지", null);
    long item = shared(null, 1, "CHECKED");

    assertThatThrownBy(
            () ->
                jdbc.update("update item set assignee_member_id = ? where id = ?", stranger, item))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 개인_짐에는_새로_사야_해요를_넣을_수_없다() {
    long item = personal(member, 1, "CHECKED");

    assertThatThrownBy(
            () -> jdbc.update("update item set needs_purchase = true where id = ?", item))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 다른_방의_멤버에게는_필수_짐의_값_행을_만들_수_없다() {
    long otherTrip = fixtures.trip();
    long stranger = fixtures.member(otherTrip, fixtures.user(9900 + otherTrip), "민지", null);
    long required = required();

    assertThatThrownBy(
            () ->
                jdbc.update(
                    """
                    insert into required_item_state (item_id, member_id, trip_id, quantity, weight_estimated, location, checked, updated_at)
                    values (?, ?, ?, 1, false, 'CHECKED', false, now())
                    """,
                    required,
                    stranger,
                    trip))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 수량이_0이면_거부한다() {
    assertThatThrownBy(() -> personal(member, 0, "CHECKED"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 필수_짐_행에는_멤버별_값을_넣지_않는다() {
    assertThatThrownBy(
            () ->
                jdbc.update(
                    """
                    insert into item (trip_id, category, name, quantity, version, created_at, updated_at)
                    values (?, 'REQUIRED', '여권', 1, 0, now(), now())
                    """,
                    trip))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 무게가_없으면_예상_무게일_수_없다() {
    assertThatThrownBy(
            () ->
                jdbc.update(
                    """
                    insert into item (trip_id, category, name, owner_member_id, quantity, weight_g,
                                      weight_estimated, location, visible, checked, version, created_at, updated_at)
                    values (?, 'PERSONAL', '양말', ?, 1, null, true, 'CHECKED', false, false, 0, now(), now())
                    """,
                    trip,
                    member))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 필수가_아닌_짐에는_멤버별_값_행을_만들_수_없다() {
    long personal = personal(member, 1, "CHECKED");

    assertThatThrownBy(
            () ->
                jdbc.update(
                    """
                    insert into required_item_state (item_id, member_id, trip_id, quantity, weight_estimated, location, checked, updated_at)
                    values (?, ?, ?, 1, false, 'CHECKED', false, now())
                    """,
                    personal,
                    member,
                    trip))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 필수_짐을_지우면_멤버별_값도_지워진다() {
    long required = required();
    jdbc.update(
        """
        insert into required_item_state (item_id, member_id, trip_id, quantity, weight_estimated, location, checked, updated_at)
        values (?, ?, ?, 1, false, 'CHECKED', true, now())
        """,
        required,
        member,
        trip);

    jdbc.update("delete from item where id = ?", required);

    assertThat(
            jdbc.queryForObject(
                "select count(*) from required_item_state where item_id = ?",
                Integer.class,
                required))
        .isZero();
  }

  @Test
  void 멤버별_값이_남아_있으면_필수_짐을_개인으로_바꿀_수_없다() {
    long required = required();
    jdbc.update(
        """
        insert into required_item_state (item_id, member_id, trip_id, quantity, weight_estimated, location, checked, updated_at)
        values (?, ?, ?, 1, false, 'CHECKED', false, now())
        """,
        required,
        member,
        trip);

    assertThatThrownBy(
            () ->
                jdbc.update(
                    """
                    update item set category = 'PERSONAL', owner_member_id = ?, quantity = 1,
                      weight_estimated = false, location = 'CHECKED', visible = false, checked = false
                    where id = ?
                    """,
                    member,
                    required))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  private long shared(Long owner, int quantity, String location) {
    return jdbc.queryForObject(
        """
        insert into item (trip_id, category, name, owner_member_id, quantity, weight_g, weight_estimated,
                          location, needs_purchase, checked, version, created_at, updated_at)
        values (?, 'SHARED', '멀티탭', ?, ?, 300, true, ?, false, false, 0, now(), now()) returning id
        """,
        Long.class,
        trip,
        owner,
        quantity,
        location);
  }

  private long personal(Long owner, int quantity, String location) {
    return jdbc.queryForObject(
        """
        insert into item (trip_id, category, name, owner_member_id, quantity, weight_g, weight_estimated,
                          location, visible, checked, version, created_at, updated_at)
        values (?, 'PERSONAL', '양말', ?, ?, 40, true, ?, false, false, 0, now(), now()) returning id
        """,
        Long.class,
        trip,
        owner,
        quantity,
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
}
