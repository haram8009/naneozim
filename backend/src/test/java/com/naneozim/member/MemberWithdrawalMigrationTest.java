package com.naneozim.member;

import static org.assertj.core.api.Assertions.assertThat;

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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

// V18이 기존 멤버 행을 바꾸지 않는지 본다(#469).
// 같은 컨테이너에 따로 스키마를 만들어 V17까지 올리고 멤버를 넣은 뒤 V18을 적용한다
@IntegrationTest
class MemberWithdrawalMigrationTest {

  private static final String SCHEMA = "v18_upgrade";

  @Autowired DataSource dataSource;

  @AfterEach
  void dropSchema() {
    new JdbcTemplate(dataSource).execute("drop schema if exists " + SCHEMA + " cascade");
  }

  @Test
  void 기존_멤버와_나간_멤버의_행은_그대로이고_탈퇴한_때는_비어_있다() {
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

    flyway(upgrade, "17").migrate();
    TripFixtures fixtures = new TripFixtures(jdbc);
    long trip = fixtures.trip();
    Instant now = Instant.parse("2026-12-10T01:00:00Z");
    fixtures.member(trip, fixtures.user(1), "하람", now);
    fixtures.member(trip, fixtures.user(2), "민지", null, now);
    List<Map<String, Object>> before = jdbc.queryForList("select * from member order by id");

    flyway(upgrade, "18").migrate();

    List<Map<String, Object>> after = jdbc.queryForList("select * from member order by id");
    assertThat(after).hasSize(2).allMatch(row -> row.get("withdrawn_at") == null);
    after.forEach(row -> row.remove("withdrawn_at"));
    assertThat(after).isEqualTo(before);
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
