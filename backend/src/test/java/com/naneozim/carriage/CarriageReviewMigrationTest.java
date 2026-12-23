package com.naneozim.carriage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.naneozim.support.IntegrationTest;
import com.naneozim.support.TripFixtures;
import com.zaxxer.hikari.HikariDataSource;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

@IntegrationTest
class CarriageReviewMigrationTest {

  private static final String SCHEMA = "v21_upgrade";

  @Autowired DataSource dataSource;

  @AfterEach
  void dropSchema() {
    new JdbcTemplate(dataSource).execute("drop schema if exists " + SCHEMA + " cascade");
  }

  @Test
  void 기존_규칙은_범위_미상이고_짐과_체크가_보존된다() {
    DriverManagerDataSource upgrade = upgradeSchema();
    JdbcTemplate jdbc = new JdbcTemplate(upgrade);

    flyway(upgrade, "20").migrate();
    TripFixtures fixtures = new TripFixtures(jdbc);
    long trip = fixtures.trip();
    long member = fixtures.member(trip, fixtures.user(1), "하람", Instant.now());
    long catalog =
        jdbc.queryForObject("select min(catalog_item_id) from carriage_rule", Long.class);
    jdbc.update(
        """
        insert into item (trip_id, category, name, catalog_item_id, owner_member_id, quantity,
            weight_estimated, checked, visible, version, created_at, updated_at)
        values (?, 'PERSONAL', '개인 짐', ?, ?, 2, false, true, false, 3, now(), now())
        """,
        trip,
        catalog,
        member);
    jdbc.update(
        """
        insert into item (trip_id, category, name, version, created_at, updated_at)
        values (?, 'REQUIRED', '필수 짐', 1, now(), now())
        """,
        trip);
    jdbc.update(
        """
        insert into required_item_state (item_id, member_id, trip_id, quantity, weight_estimated, checked, updated_at)
        select id, ?, trip_id, 1, false, true, now() from item where category = 'REQUIRED'
        """,
        member);
    var items = jdbc.queryForList("select * from item order by id");
    var checks = jdbc.queryForList("select * from required_item_state");
    var rules = jdbc.queryForList("select * from carriage_rule order by id");

    flyway(upgrade, "21").migrate();

    assertThat(jdbc.queryForList("select * from item order by id")).isEqualTo(items);
    assertThat(jdbc.queryForList("select * from required_item_state")).isEqualTo(checks);
    List<Map<String, Object>> after = jdbc.queryForList("select * from carriage_rule order by id");
    for (var rule : after) {
      assertThat(rule.remove("scope")).isEqualTo("UNKNOWN");
      assertThat(rule.remove("manual_check_required")).isEqualTo(true);
    }
    assertThat(after).isEqualTo(rules);
    assertThat(jdbc.queryForList("select distinct status from carriage_review", String.class))
        .containsExactly("UNREVIEWED");
    assertThat(jdbc.queryForObject("select count(*) from carriage_review", Long.class))
        .isEqualTo(2 * jdbc.queryForObject("select count(*) from catalog_item", Long.class));
    assertThatThrownBy(() -> jdbc.update("update carriage_rule set scope = 'OTHER'"))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThatThrownBy(() -> jdbc.update("update carriage_review set status = 'EXEMPT'"))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThat(
            jdbc.update(
                """
        update carriage_review set status = 'RULED', reviewed_at = current_date,
            review_due_at = current_date + 30, evidence = '검토 근거'
        where catalog_item_id = ? and route = 'DOMESTIC'
        """,
                catalog))
        .isOne();
    assertThat(
            jdbc.queryForObject(
                "select status from carriage_review where catalog_item_id = ? and route = 'INTERNATIONAL'",
                String.class,
                catalog))
        .isEqualTo("UNREVIEWED");
  }

  @Test
  void 검토_데이터를_넣어도_짐은_그대로이고_위치_필수_품목은_전과_같다() {
    DriverManagerDataSource upgrade = upgradeSchema();
    JdbcTemplate jdbc = new JdbcTemplate(upgrade);
    flyway(upgrade, "22.2").migrate();
    TripFixtures fixtures = new TripFixtures(jdbc);
    long trip = fixtures.trip();
    long member = fixtures.member(trip, fixtures.user(1), "하람", Instant.now());
    jdbc.update(
        """
        insert into item (trip_id, category, name, catalog_item_id, owner_member_id, quantity,
            location, weight_estimated, checked, visible, version, created_at, updated_at)
        select ?, 'PERSONAL', c.name, c.id, ?, 2, 'CABIN', false, true, false, 3, now(), now()
        from catalog_item c
        """,
        trip,
        member);
    var items = jdbc.queryForList("select * from item order by id");
    var members = jdbc.queryForList("select * from member order by id");
    var ruled = jdbc.queryForList("select distinct catalog_item_id from carriage_rule order by 1");
    // 판정(금지·제한)과 개수 한도는 손소독제 위탁만 바뀐다
    String verdicts =
        """
        select c.name, r.location, r.verdict, r.max_quantity from carriage_rule r
        join catalog_item c on c.id = r.catalog_item_id
        where c.name <> '손소독제' and r.id <= ? order by r.id
        """;
    long last = jdbc.queryForObject("select max(id) from carriage_rule", Long.class);
    var before = jdbc.queryForList(verdicts, last);

    flyway(upgrade, "23").migrate();

    assertThat(jdbc.queryForList("select * from item order by id")).isEqualTo(items);
    assertThat(jdbc.queryForList("select * from member order by id")).isEqualTo(members);
    assertThat(
            jdbc.queryForList(
                "select id as catalog_item_id from catalog_item where restricted order by 1"))
        .isEqualTo(ruled);
    assertThat(jdbc.queryForList(verdicts, last)).isEqualTo(before);
    assertThat(
            jdbc.queryForList(
                "select distinct review_due_at::text from carriage_review order by 1",
                String.class))
        .containsExactly("2027-03-21", "2027-06-21");
  }

  private DriverManagerDataSource upgradeSchema() {
    HikariDataSource app = (HikariDataSource) dataSource;
    return new DriverManagerDataSource(
        app.getJdbcUrl() + (app.getJdbcUrl().contains("?") ? "&" : "?") + "currentSchema=" + SCHEMA,
        app.getUsername(),
        app.getPassword());
  }

  private static Flyway flyway(DataSource upgrade, String target) {
    return Flyway.configure()
        .dataSource(upgrade)
        .schemas(SCHEMA)
        .locations("classpath:db/migration")
        .target(target)
        .load();
  }
}
