package com.naneozim.reference;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.reference.application.Catalog;
import com.naneozim.reference.application.CatalogMatch;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.TripFixtures;
import com.zaxxer.hikari.HikariDataSource;
import java.time.Instant;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

// 다른 물건을 가리키던 별칭(V29, #643, docs/plan/ai-alias-audit.md)
@IntegrationTest
class CatalogAliasFixTest {

  private static final String SCHEMA = "v29_upgrade";

  @Autowired DataSource dataSource;
  @Autowired Catalog catalog;

  @AfterEach
  void dropSchema() {
    new JdbcTemplate(dataSource).execute("drop schema if exists " + SCHEMA + " cascade");
  }

  @Test
  void 수영모는_수영복과_다른_품목이다() {
    assertThat(catalog.match("수영 모"))
        .hasValueSatisfying(
            m -> {
              assertThat(m.name()).isEqualTo("수영모");
              assertThat(m.defaultWeightG()).isEqualTo(50);
              assertThat(m.restricted()).isFalse();
            });
    assertThat(catalog.match("비키니")).map(CatalogMatch::name).contains("수영복");
  }

  @Test
  void 랜턴은_맞는_품목이_없고_손전등은_그대로다() {
    assertThat(catalog.match("랜턴")).isEmpty();
    assertThat(catalog.match("손전등")).map(CatalogMatch::name).contains("손전등");
  }

  @Test
  void 핫팩으로_묶은_손난로는_그대로다() {
    assertThat(catalog.match("손난로")).map(CatalogMatch::name).contains("핫팩");
    assertThat(catalog.match("주머니난로")).map(CatalogMatch::name).contains("핫팩");
  }

  @Test
  void 저장한_짐은_그대로이고_이름_키만_새_품목으로_옮긴다() {
    DriverManagerDataSource upgrade = upgradeSchema();
    JdbcTemplate jdbc = new JdbcTemplate(upgrade);
    flyway(upgrade, "28").migrate();
    TripFixtures fixtures = new TripFixtures(jdbc);
    long trip = fixtures.trip();
    long user = fixtures.user(1);
    long other = fixtures.user(2);
    long member = fixtures.member(trip, user, "하람", Instant.now());
    jdbc.update(
        """
        insert into item (trip_id, category, name, catalog_item_id, owner_member_id, quantity,
            weight_g, weight_estimated, checked, visible, version, created_at, updated_at)
        select ?, 'PERSONAL', a.alias, a.catalog_item_id, ?, 1, 150, true, true, false, 3, now(), now()
        from catalog_alias a where a.alias in ('수영모', '랜턴')
        """,
        trip,
        member);
    // 별칭으로 맞아 옛 품목의 키로 저장한 행
    jdbc.update(
        """
        insert into favorite_item(user_id, identity_key, catalog_item_id, name, quantity, weight_estimated)
        select ?, 'c:' || catalog_item_id, catalog_item_id, alias, 1, true
        from catalog_alias where alias in ('수영모', '랜턴')
        """,
        user);
    // 이름 키로 저장한 행
    jdbc.update(
        """
        insert into favorite_item(user_id, identity_key, name, quantity, weight_g, weight_estimated)
        values (?, 'n:수영모', '수영 모', 2, 70, false), (?, 'n:부적', '부적', 1, null, false)
        """,
        other,
        other);
    jdbc.update(
        """
        insert into recommendation_exclusion(user_id, identity_key, name)
        values (?, 'n:수영모', '수영모'), (?, 'n:부적', '부적')
        """,
        user,
        user);
    jdbc.update(
        """
        insert into recommendation_exclusion(user_id, identity_key, name)
        select ?, 'c:' || catalog_item_id, alias from catalog_alias where alias = '수영모'
        """,
        other);
    long swimsuit =
        jdbc.queryForObject("select id from catalog_item where name = '수영복'", Long.class);
    var items = jdbc.queryForList("select * from item order by id");
    String favorites = "select * from favorite_item where user_id = ? order by id";
    var matched = jdbc.queryForList(favorites, user);

    flyway(upgrade, "29").migrate();

    assertThat(jdbc.queryForList("select * from item order by id")).isEqualTo(items).hasSize(2);
    assertThat(jdbc.queryForList(favorites, user)).isEqualTo(matched).hasSize(2);
    long cap = jdbc.queryForObject("select id from catalog_item where name = '수영모'", Long.class);
    assertThat(
            jdbc.queryForList(
                """
                select identity_key || ' ' || name || ' ' || quantity || ' ' || coalesce(weight_g, 0)
                from favorite_item where user_id = ? order by id
                """,
                String.class,
                other))
        .containsExactly("c:" + cap + " 수영 모 2 70", "n:부적 부적 1 0");
    assertThat(
            jdbc.queryForList(
                "select identity_key from recommendation_exclusion order by id", String.class))
        .containsExactly("c:" + cap, "n:부적", "c:" + swimsuit);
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
