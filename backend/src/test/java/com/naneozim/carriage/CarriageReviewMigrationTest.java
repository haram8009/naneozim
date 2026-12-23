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

    jdbc.update(
        """
        insert into carriage_rule (catalog_item_id, route, location, verdict, source_url, effective_date)
        select id, 'INTERNATIONAL', 'CABIN', 'FORBIDDEN', 'https://example.org', current_date
        from catalog_item where name in ('샴푸', '스킨케어')
        """);
    jdbc.update(
        """
        update carriage_rule set verdict = 'FORBIDDEN', max_quantity = 1
        where location = 'CABIN' and catalog_item_id = (select id from catalog_item where name = '선크림')
        """);
    var overrides =
        jdbc.queryForList(
            """
        select r.* from carriage_rule r join catalog_item c on r.catalog_item_id = c.id
        where r.route is not null or c.name = '선크림' order by r.id
        """);
    flyway(upgrade, "23").migrate();
    assertThat(jdbc.queryForList("select * from carriage_rule order by id")).containsAll(overrides);
    assertThat(
            jdbc.queryForObject(
                """
        select verdict from carriage_rule r join catalog_item c on c.id = r.catalog_item_id
        where c.name = '세면도구' and route = 'INTERNATIONAL' and location = 'CABIN'
        """,
                String.class))
        .isEqualTo("LIMITED");
    assertThat(jdbc.queryForList("select * from item order by id")).isEqualTo(items);
    assertThat(jdbc.queryForList("select * from required_item_state")).isEqualTo(checks);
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
