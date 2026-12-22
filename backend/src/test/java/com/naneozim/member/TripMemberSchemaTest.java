package com.naneozim.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.naneozim.member.domain.Member;
import com.naneozim.member.domain.MemberRepository;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.TripFixtures;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

// trip·member 제약 (data-model 사람과 여행방)
@IntegrationTest
class TripMemberSchemaTest {

  private static final Instant NOW = Instant.parse("2026-12-10T01:00:00Z");

  @Autowired JdbcTemplate jdbc;
  @Autowired MemberRepository members;

  TripFixtures fixtures;

  @BeforeEach
  void setUp() {
    fixtures = new TripFixtures(jdbc);
  }

  @Test
  void 같은_방의_나가지_않은_멤버끼리_이름이_겹치면_거부한다() {
    long trip = fixtures.trip();
    fixtures.member(trip, fixtures.user(8001), "하람", null);

    assertThatThrownBy(() -> fixtures.member(trip, fixtures.user(8002), "하람", null))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 나간_멤버의_이름은_다시_쓸_수_있다() {
    long trip = fixtures.trip();
    fixtures.member(trip, fixtures.user(8003), "하람", null, NOW);

    long again = fixtures.member(trip, fixtures.user(8004), "하람", null);
    assertThat(again).isPositive();
  }

  @Test
  void 다른_방에서는_같은_이름을_쓸_수_있다() {
    fixtures.member(fixtures.trip(), fixtures.user(8005), "하람", null);
    long other = fixtures.member(fixtures.trip(), fixtures.user(8006), "하람", null);
    assertThat(other).isPositive();
  }

  @Test
  void 같은_사람이_같은_방에_멤버_행을_두_개_가질_수_없다() {
    long trip = fixtures.trip();
    long user = fixtures.user(8007);
    fixtures.member(trip, user, "하람", null, NOW);

    assertThatThrownBy(() -> fixtures.member(trip, user, "하람2", null))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 끝나는_날이_시작하는_날보다_앞이면_거부한다() {
    assertThatThrownBy(
            () ->
                jdbc.update(
                    """
                    insert into trip (public_id, destination, route, start_date, end_date, created_at)
                    values (substr(md5(random()::text), 1, 12), '오사카', 'DOMESTIC', ?, ?, now())
                    """,
                    LocalDate.of(2026, 12, 23),
                    LocalDate.of(2026, 12, 22)))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 시작하는_날에_끝나는_여행은_된다() {
    int rows =
        jdbc.update(
            """
            insert into trip (public_id, destination, route, start_date, end_date, created_at)
            values (substr(md5(random()::text), 1, 12), '오사카', 'DOMESTIC', ?, ?, now())
            """,
            LocalDate.of(2026, 12, 23),
            LocalDate.of(2026, 12, 23));
    assertThat(rows).isEqualTo(1);
  }

  @Test
  void 노선은_DOMESTIC과_INTERNATIONAL만_된다() {
    assertThatThrownBy(
            () ->
                jdbc.update(
                    """
                    insert into trip (public_id, destination, route, start_date, end_date, created_at)
                    values (substr(md5(random()::text), 1, 12), '오사카', 'SPACE', current_date, current_date, now())
                    """))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 방장은_있는_멤버여야_한다() {
    long trip = fixtures.trip();
    long host = fixtures.member(trip, fixtures.user(8008), "하람", null);
    jdbc.update("update trip set host_member_id = ? where id = ?", host, trip);

    assertThatThrownBy(
            () -> jdbc.update("update trip set host_member_id = ? where id = ?", -1L, trip))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 다른_방의_멤버는_방장이_될_수_없다() {
    long trip = fixtures.trip();
    long otherTrip = fixtures.trip();
    long outsider = fixtures.member(otherTrip, fixtures.user(8009), "민수", null);

    assertThatThrownBy(
            () -> jdbc.update("update trip set host_member_id = ? where id = ?", outsider, trip))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 한_방에서_여러_명이_탈퇴할_수_있고_엔티티로도_읽는다() {
    long trip = fixtures.trip();
    long first = fixtures.member(trip, fixtures.user(8010), "민지", null);
    long second = fixtures.member(trip, fixtures.user(8011), "준호", null, NOW);

    fixtures.withdraw(first, NOW);
    fixtures.withdraw(second, NOW);

    assertThat(members.findAllById(List.of(first, second)))
        .hasSize(2)
        .allMatch(Member::hasLeft)
        .noneMatch(m -> m.belongsTo(0));
  }

  @Test
  void 계정_연결과_탈퇴한_때와_나간_때가_어긋나면_거부한다() {
    long member = fixtures.member(fixtures.trip(), fixtures.user(8012), "민지", null);

    for (String wrong :
        new String[] {
          "user_id = null, left_at = now()",
          "withdrawn_at = now(), left_at = now()",
          "user_id = null, withdrawn_at = now()"
        }) {
      assertThatThrownBy(() -> jdbc.update("update member set " + wrong + " where id = ?", member))
          .as(wrong)
          .isInstanceOf(DataIntegrityViolationException.class)
          .hasMessageContaining("member_withdrawn_ck");
    }
  }

  private void insertTrip(String publicId) {
    jdbc.update(
        """
        insert into trip (public_id, destination, route, start_date, end_date, created_at)
        values (?, '오사카', 'DOMESTIC', current_date, current_date, now())
        """,
        publicId);
  }

  @Test
  void 공개_ID가_겹치면_거부한다() {
    insertTrip("dupPublicId1");

    assertThatThrownBy(() -> insertTrip("dupPublicId1"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void 공개_ID는_비울_수_없고_12자_base64url_모양이어야_한다() {
    for (String wrong :
        new String[] {null, "short", "13charsLong_x", "has space12", "with/slash12"}) {
      assertThatThrownBy(() -> insertTrip(wrong))
          .as(String.valueOf(wrong))
          .isInstanceOf(DataIntegrityViolationException.class);
    }
  }
}
