package com.naneozim.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.naneozim.support.IntegrationTest;
import com.naneozim.support.TripFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

// tag_item·destination_profile·trip_recommendation·member.initial_items_chosen_at 제약(설계 ai-packing
// 7장).
// 기준 데이터 테이블에 행을 남기지 않도록 테스트마다 되돌린다
@IntegrationTest
@Transactional
class RecommendationSchemaTest {

  @Autowired JdbcTemplate jdbc;

  TripFixtures fixtures;
  long boardGame;

  @BeforeEach
  void setUp() {
    fixtures = new TripFixtures(jdbc);
    // tag_item 데이터(V11)에 없는 품목이어야 같은 키로 넣을 수 있다
    boardGame = jdbc.queryForObject("select id from catalog_item where name = '보드게임'", Long.class);
  }

  // tag_item

  @Test
  void 검토한_태그_품목은_넣을_수_있다() {
    assertThat(tagItem("WATER", null, "PERSONAL", 1, 0)).isEqualTo(1);
    assertThat(tagItem("HOT", "INTERNATIONAL", "PERSONAL", 1, 0)).isEqualTo(1);
  }

  @Test
  void 열아홉_개_밖의_태그는_거부한다() {
    assertThatThrownBy(() -> tagItem("SNOW", null, "PERSONAL", 1, 0))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 분류는_SHARED_REQUIRED_PERSONAL만_된다() {
    assertThatThrownBy(() -> tagItem("WATER", null, "PRIVATE", 1, 0))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 노선은_비우거나_DOMESTIC_INTERNATIONAL만_된다() {
    assertThatThrownBy(() -> tagItem("WATER", "SPACE", "PERSONAL", 1, 0))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 수량이_늘_0이면_거부한다() {
    assertThatThrownBy(() -> tagItem("WATER", null, "PERSONAL", 0, 0))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 수량이_음수면_거부한다() {
    assertThatThrownBy(() -> tagItem("HOT", null, "PERSONAL", -1, 1))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 같은_태그의_같은_품목은_한_행만_된다() {
    tagItem("WATER", null, "PERSONAL", 1, 0);
    assertThatThrownBy(() -> tagItem("WATER", "DOMESTIC", "SHARED", 1, 0))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 없는_품목은_거부한다() {
    boardGame = -1;
    assertThatThrownBy(() -> tagItem("WATER", null, "PERSONAL", 1, 0))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  // destination_profile

  @Test
  void 같은_목적지_노선_출발_월_태그_버전은_한_행만_된다() {
    profile("virtualisland", "INTERNATIONAL", 6, true, "{HOT,WATER}", "GENERATED");
    assertThat(profile("virtualisland", "DOMESTIC", 6, true, "{HOT}", "GENERATED")).isEqualTo(1);
    assertThatThrownBy(() -> profile("virtualisland", "INTERNATIONAL", 6, true, "{HOT}", "SEEDED"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 출발_월이_12보다_크면_거부한다() {
    assertThatThrownBy(
            () -> profile("virtualisland", "INTERNATIONAL", 13, true, "{HOT}", "GENERATED"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 출발_월이_1보다_작으면_거부한다() {
    assertThatThrownBy(
            () -> profile("virtualisland", "INTERNATIONAL", 0, true, "{HOT}", "GENERATED"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 프로필_태그에_열아홉_개_밖의_값은_거부한다() {
    assertThatThrownBy(
            () -> profile("virtualisland", "INTERNATIONAL", 6, true, "{HOT,SNOW}", "GENERATED"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 모르는_여행지는_태그가_없다() {
    assertThat(profile("qwer", "INTERNATIONAL", 6, false, "{}", "GENERATED")).isEqualTo(1);
    assertThatThrownBy(() -> profile("asdf", "INTERNATIONAL", 6, false, "{HOT}", "GENERATED"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 출처는_SEEDED와_GENERATED만_된다() {
    assertThatThrownBy(() -> profile("virtualisland", "INTERNATIONAL", 6, true, "{HOT}", "MANUAL"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 목적지_키는_비울_수_없다() {
    assertThatThrownBy(() -> profile("", "INTERNATIONAL", 6, true, "{HOT}", "GENERATED"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  // trip_recommendation

  @Test
  void 방마다_추천_상태는_한_행이다() {
    long trip = fixtures.trip();
    assertThat(recommendation(trip, "READY", "{HOT,WATER}")).isEqualTo(1);
    assertThatThrownBy(() -> recommendation(trip, "NONE", "{}"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 추천_상태는_READY_NONE_SKIPPED_OFF만_된다() {
    assertThat(recommendation(fixtures.trip(), "NONE", "{}")).isEqualTo(1);
    assertThat(recommendation(fixtures.trip(), "SKIPPED", "{}")).isEqualTo(1);
    assertThat(recommendation(fixtures.trip(), "OFF", "{}")).isEqualTo(1);
    long failed = fixtures.trip();
    assertThatThrownBy(() -> recommendation(failed, "FAILED", "{}"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void READY는_태그가_있어야_한다() {
    long trip = fixtures.trip();
    assertThatThrownBy(() -> recommendation(trip, "READY", "{}"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void READY가_아니면_태그가_없다() {
    long trip = fixtures.trip();
    assertThatThrownBy(() -> recommendation(trip, "SKIPPED", "{HOT}"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 방_추천_태그에_열아홉_개_밖의_값은_거부한다() {
    long trip = fixtures.trip();
    assertThatThrownBy(() -> recommendation(trip, "READY", "{HOT,SNOW}"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 없는_방의_추천은_거부한다() {
    assertThatThrownBy(() -> recommendation(-1, "OFF", "{}"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  // member

  @Test
  void 처음_짐을_고른_시각의_DB_기본값은_비어_있다() {
    long member = fixtures.member(fixtures.trip(), fixtures.user(8801), "하람", null);
    assertThat(
            jdbc.queryForObject(
                "select initial_items_chosen_at is null from member where id = ?",
                Boolean.class,
                member))
        .isTrue();
  }

  private int tagItem(String tag, String route, String category, int base, int perNight) {
    return jdbc.update(
        """
        insert into tag_item (tag, route, catalog_item_id, category, base_quantity, per_night_quantity,
                              sort_order, reviewed_at)
        values (?, ?, ?, ?, ?, ?, 1, date '2026-12-21')
        """,
        tag,
        route,
        boardGame,
        category,
        base,
        perNight);
  }

  private int profile(
      String key, String route, int month, boolean known, String tags, String source) {
    return jdbc.update(
        """
        insert into destination_profile (destination_key, route, start_month, tag_version, known, tags,
                                         source, created_at)
        values (?, ?, ?, 1, ?, ?::varchar[], ?, now())
        """,
        key,
        route,
        month,
        known,
        tags,
        source);
  }

  private int recommendation(long trip, String status, String tags) {
    return jdbc.update(
        "insert into trip_recommendation (trip_id, status, tags) values (?, ?, ?::varchar[])",
        trip,
        status,
        tags);
  }
}
