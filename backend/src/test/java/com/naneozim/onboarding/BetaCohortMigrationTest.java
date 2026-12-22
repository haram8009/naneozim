package com.naneozim.onboarding;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.support.IntegrationTest;
import com.zaxxer.hikari.HikariDataSource;
import java.util.Map;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

// V16(여행방 실제·모의 분류, #338)이 그 전에 만든 방을 미분류(null)로 두는지 본다.
// 같은 컨테이너에 따로 스키마를 만들어 V15까지 올리고 방을 넣은 뒤 V16을 적용한다
@IntegrationTest
class BetaCohortMigrationTest {

  private static final String SCHEMA = "v16_upgrade";

  @Autowired DataSource dataSource;

  @AfterEach
  void dropSchema() {
    new JdbcTemplate(dataSource).execute("drop schema if exists " + SCHEMA + " cascade");
  }

  @Test
  void 이전에_만든_방은_미분류로_남고_나머지_값은_그대로다() {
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

    flyway(upgrade, "15").migrate();
    long trip =
        jdbc.queryForObject(
            """
            insert into trip (public_id, destination, route, start_date, end_date, created_at)
            values ('AbCdEfGhIjKl', '오키나와', 'INTERNATIONAL', date '2026-12-20', date '2026-12-23', now())
            returning id
            """,
            Long.class);
    Map<String, Object> before = jdbc.queryForMap("select * from trip where id = ?", trip);

    flyway(upgrade, "16").migrate();

    Map<String, Object> after = jdbc.queryForMap("select * from trip where id = ?", trip);
    assertThat(after).containsEntry("beta_cohort", null);
    after.remove("beta_cohort");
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
