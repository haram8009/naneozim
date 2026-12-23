package com.naneozim.favorite;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.favorite.domain.FavoriteKey;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.TripFixtures;
import com.zaxxer.hikari.HikariDataSource;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

@IntegrationTest
class FavoriteKeyTest {

  private static final String SCHEMA = "favorite_key_upgrade";

  @Autowired DataSource dataSource;

  @AfterEach
  void dropSchema() {
    new JdbcTemplate(dataSource).execute("drop schema if exists " + SCHEMA + " cascade");
  }

  @Test
  void 이름의_모든_공백과_남겨야_할_문자를_자바와_같이_처리한다() {
    JdbcTemplate db = new JdbcTemplate(dataSource);
    String spaces =
        " \t\n\u000b\f\r\u00a0\u1680\u2000\u2001\u2002\u2003\u2004\u2005\u2006"
            + "\u2007\u2008\u2009\u200a\u2028\u2029\u202f\u205f\u3000\u0085\u200b";
    for (char c : spaces.toCharArray()) {
      String name = "ABC" + c + "가";
      assertThat(db.queryForObject("select favorite_key(null,?)", String.class, name))
          .as("U+%04X", (int) c)
          .isEqualTo(FavoriteKey.of(null, name));
    }
    assertThat(db.queryForObject("select favorite_key(42,'가방')", String.class))
        .isEqualTo(FavoriteKey.of(42L, "가방"));
  }

  @Test
  void 옛_키가_겹치면_최근_저장과_보류를_남기고_저장한_짐의_제외를_푼다() {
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

    flyway(upgrade, "25").migrate();
    var f = new TripFixtures(jdbc);
    long user = f.user(1);
    long member = f.member(f.trip(), user, "하람", null);
    jdbc.update(
        """
        insert into favorite_item(user_id,identity_key,name,quantity,weight_estimated) values
        (?,'n:가방','가방',1,false),(?,'n:가\u00a0방','가\u00a0방',2,true)
        """,
        user,
        user);
    jdbc.update(
        """
        insert into recommendation_exclusion(user_id,identity_key,name) values
        (?,'n:가\u2007방','가\u2007방'),(?,'n:베개','베개'),(?,'n:베\u202f개','베\u202f개'),
        (?,'n:침낭','침\u0085낭')
        """,
        user,
        user,
        user,
        user);
    jdbc.update(
        """
        insert into item_recommendation(member_id,user_id,identity_key,item_id,item_version,action) values
        (?,?,'n:필\u1680통',101,0,'LATER'),(?,?,'n:필통',102,0,'SHOWN')
        """,
        member,
        user,
        member,
        user);

    flyway(upgrade, "26").migrate();

    assertThat(
            jdbc.queryForObject(
                "select quantity from favorite_item where identity_key='n:가방'", Integer.class))
        .isEqualTo(2);
    assertThat(jdbc.queryForList("select identity_key from recommendation_exclusion", String.class))
        .containsExactlyInAnyOrder("n:베개", "n:침\u0085낭");
    assertThat(
            jdbc.queryForList("select identity_key||action from item_recommendation", String.class))
        .containsExactly("n:필통LATER");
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
