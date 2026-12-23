package com.naneozim.item;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.support.IntegrationTest;
import com.naneozim.support.TripFixtures;
import com.zaxxer.hikari.HikariDataSource;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

// V27이 이미 있는 짐을 바꾸지 않는지 본다(#442). 따로 만든 스키마를 V26까지 올리고 짐을 넣은 뒤 V27을 적용한다
@IntegrationTest
class ItemConditionMigrationTest {

  private static final String SCHEMA = "v26_upgrade";

  @Autowired DataSource dataSource;

  @AfterEach
  void dropSchema() {
    new JdbcTemplate(dataSource).execute("drop schema if exists " + SCHEMA + " cascade");
  }

  @Test
  void 이미_있는_짐은_그대로이고_무게_출처와_조건은_비어_있다() {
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
    flyway(upgrade, "26").migrate();
    TripFixtures fixtures = new TripFixtures(jdbc);
    long trip = fixtures.trip();
    long member = fixtures.member(trip, fixtures.user(1), "하람", null);
    jdbc.update(
        """
        insert into item (trip_id, category, name, owner_member_id, quantity, weight_g,
                          weight_estimated, checked, visible, version, created_at, updated_at)
        values (?, 'PERSONAL', '부적', ?, 2, 300, true, false, false, 0, now(), now())
        """,
        trip,
        member);
    List<Map<String, Object>> before = jdbc.queryForList("select * from item");

    flyway(upgrade, "27").migrate();

    List<Map<String, Object>> after = jdbc.queryForList("select * from item");
    assertThat(after)
        .hasSize(1)
        .allMatch(row -> row.get("weight_source") == null && row.get("conditions") == null);
    after.forEach(row -> row.keySet().removeAll(List.of("weight_source", "conditions")));
    assertThat(after).isEqualTo(before);
    assertThat(
            jdbc.queryForObject(
                "select count(*) from carriage_review where rule_version <> 1", Long.class))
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
}
