package com.naneozim.trip;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.support.IntegrationTest;
import com.zaxxer.hikari.HikariDataSource;
import java.util.List;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

// V13이 기존 여행방에 공개 ID를 채우는지 본다(#305, ADR 0009).
// 같은 컨테이너에 따로 스키마를 만들어 V12까지 올리고 방을 넣은 뒤 V13을 적용한다
@IntegrationTest
class TripPublicIdMigrationTest {

  private static final String SCHEMA = "v13_upgrade";

  @Autowired DataSource dataSource;

  @AfterEach
  void dropSchema() {
    new JdbcTemplate(dataSource).execute("drop schema if exists " + SCHEMA + " cascade");
  }

  @Test
  void 기존_방마다_서로_다른_12자_공개_ID를_채우고_기본값은_남기지_않는다() {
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

    flyway(upgrade, "12").migrate();
    for (int i = 0; i < 20; i++) {
      jdbc.update(
          """
          insert into trip (destination, route, start_date, end_date, created_at)
          values ('오사카', 'INTERNATIONAL', date '2026-12-20', date '2026-12-23', now())
          """);
    }
    flyway(upgrade, "13").migrate();

    List<String> ids = jdbc.queryForList("select public_id from trip", String.class);
    assertThat(ids)
        .hasSize(20)
        .doesNotHaveDuplicates()
        .allMatch(id -> id.matches("[A-Za-z0-9_-]{12}"));
    assertThat(
            jdbc.queryForObject(
                """
                select column_default from information_schema.columns
                where table_schema = ? and table_name = 'trip' and column_name = 'public_id'
                """,
                String.class,
                SCHEMA))
        .as("새 방은 애플리케이션이 만든다")
        .isNull();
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
