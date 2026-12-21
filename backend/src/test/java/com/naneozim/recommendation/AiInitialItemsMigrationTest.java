package com.naneozim.recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.support.IntegrationTest;
import com.zaxxer.hikari.HikariDataSource;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

// V10(여행지 맞춤 초기 짐 스키마)이 그 전에 있던 짐·참여 데이터를 그대로 두는지 본다(작업표 T04, api.md 기존 데이터).
// 같은 컨테이너에 따로 스키마를 만들어 V9까지 올리고 데이터를 넣은 뒤 V10을 적용한다
@IntegrationTest
class AiInitialItemsMigrationTest {

  private static final String SCHEMA = "v10_upgrade";
  private static final OffsetDateTime JOINED =
      OffsetDateTime.of(2026, 12, 1, 3, 0, 0, 0, ZoneOffset.UTC);
  private static final OffsetDateTime LATER_JOINED = JOINED.plusDays(2);

  @Autowired DataSource dataSource;

  @AfterEach
  void dropSchema() {
    new JdbcTemplate(dataSource).execute("drop schema if exists " + SCHEMA + " cascade");
  }

  @Test
  void 기존_짐과_참여_데이터는_그대로이고_기존_멤버는_참여_시각에_짐을_고른_것으로_채운다() {
    HikariDataSource app = (HikariDataSource) dataSource;
    DriverManagerDataSource upgrade =
        new DriverManagerDataSource(
            app.getJdbcUrl()
                + (app.getJdbcUrl().contains("?") ? "&" : "?")
                + "currentSchema="
                + SCHEMA,
            app.getUsername(),
            app.getPassword());
    JdbcTemplate jdbc = new JdbcTemplate(upgrade);

    flyway(upgrade, "9").migrate();
    long user =
        jdbc.queryForObject(
            "insert into app_user (kakao_user_id, created_at) values (1, now()) returning id",
            Long.class);
    long other =
        jdbc.queryForObject(
            "insert into app_user (kakao_user_id, created_at) values (2, now()) returning id",
            Long.class);
    long trip =
        jdbc.queryForObject(
            """
        insert into trip (destination, route, start_date, end_date, created_at)
        values ('오키나와', 'INTERNATIONAL', date '2026-12-20', date '2026-12-23', now()) returning id
        """,
            Long.class);
    long host = member(jdbc, trip, user, "하람", JOINED, null);
    long left = member(jdbc, trip, other, "민수", LATER_JOINED, LATER_JOINED.plusHours(1));
    jdbc.update("update trip set host_member_id = ? where id = ?", host, trip);
    jdbc.update(
        """
        insert into item (trip_id, category, name, owner_member_id, quantity, weight_g, weight_estimated,
                          visible, checked, version, created_at, updated_at)
        values (?, 'PERSONAL', '수영복', ?, 1, 150, true, false, false, 0, now(), now())
        """,
        trip,
        host);
    jdbc.update(
        """
        insert into item (trip_id, category, name, quantity, weight_estimated, needs_purchase, checked,
                          version, created_at, updated_at)
        values (?, 'SHARED', '돗자리', 1, false, false, false, 0, now(), now())
        """,
        trip);
    jdbc.update(
        """
        insert into member_baggage (member_id, no_flight, cabin_allowance_g, checked_allowance_g, updated_at)
        values (?, false, 7000, 15000, now())
        """,
        host);
    List<Map<String, Object>> itemsBefore = jdbc.queryForList("select * from item order by id");
    List<Map<String, Object>> membersBefore = jdbc.queryForList("select * from member order by id");
    List<Map<String, Object>> baggageBefore = jdbc.queryForList("select * from member_baggage");
    Map<String, Object> tripBefore = jdbc.queryForMap("select * from trip where id = ?", trip);

    flyway(upgrade, "10").migrate();

    assertThat(jdbc.queryForList("select * from item order by id")).isEqualTo(itemsBefore);
    List<Map<String, Object>> membersAfter = jdbc.queryForList("select * from member order by id");
    membersAfter.forEach(row -> row.remove("initial_items_chosen_at"));
    assertThat(membersAfter).isEqualTo(membersBefore);
    assertThat(jdbc.queryForList("select * from member_baggage")).isEqualTo(baggageBefore);
    assertThat(jdbc.queryForMap("select * from trip where id = ?", trip)).isEqualTo(tripBefore);
    assertThat(chosenAt(jdbc, host)).isEqualTo(JOINED);
    assertThat(chosenAt(jdbc, left)).isEqualTo(LATER_JOINED);
    assertThat(
            jdbc.queryForObject(
                "select count(*) from member where initial_items_chosen_at <> joined_at",
                Long.class))
        .isZero();
  }

  private static Flyway flyway(DataSource upgrade, String target) {
    return Flyway.configure()
        .dataSource(upgrade)
        .schemas(SCHEMA)
        .locations("classpath:db/migration")
        .target(target)
        .load();
  }

  private static long member(
      JdbcTemplate jdbc,
      long trip,
      long user,
      String name,
      OffsetDateTime joinedAt,
      OffsetDateTime leftAt) {
    return jdbc.queryForObject(
        """
        insert into member (trip_id, user_id, name, joined_at, left_at, last_opened_at)
        values (?, ?, ?, ?, ?, ?) returning id
        """,
        Long.class,
        trip,
        user,
        name,
        joinedAt,
        leftAt,
        joinedAt);
  }

  private static OffsetDateTime chosenAt(JdbcTemplate jdbc, long member) {
    return jdbc.queryForObject(
            "select initial_items_chosen_at from member where id = ?", OffsetDateTime.class, member)
        .withOffsetSameInstant(ZoneOffset.UTC);
  }
}
