package com.naneozim.support;

import com.naneozim.reference.application.Catalog;
import com.naneozim.reference.application.CatalogMatch;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;

/** 화면 연동 확인에만 쓰는 합성 여행방. 새 Testcontainers DB에만 넣는다. */
@TestConfiguration(proxyBeanMethods = false)
public class PackingScenarios {
  @Bean
  ApplicationRunner packingRooms(JdbcTemplate db, Catalog catalog, FakeResponsesClient fake) {
    return args -> {
      var f = new TripFixtures(db);
      var today = LocalDate.now(ZoneId.of("Asia/Seoul"));
      for (int code : new int[] {44701, 45301, 45901, 43801}) {
        long user = f.user(code);
        for (int i = 1; i <= (code == 45901 || code == 43801 ? 1 : 4); i++) {
          long trip = f.trip();
          db.update(
              "insert into invite(trip_id,token,created_at) values(?,?,now())",
              trip,
              java.util.UUID.randomUUID().toString());
          var end = code == 45301 ? today.minusDays(1) : today.plusDays(1);
          db.update(
              "update trip set start_date=?,end_date=?,beta_cohort=? where id=?",
              end.minusDays(1),
              end,
              i == 4 ? "DEMO" : "REAL",
              trip);
          long member = join(db, f, trip, user, "하람");
          if (code == 44701 && i != 3) add(db, catalog, trip, member, "목베개", "필통");
          if (code == 45301) {
            add(db, catalog, trip, member, "목베개");
            if (i == 3) {
              add(db, catalog, trip, member, "목베개", "필통", "필통");
              long friend = join(db, f, trip, f.user(45302), "친구");
              add(db, catalog, trip, friend, "친구모자");
            }
          }
          if (code == 45901) {
            add(db, catalog, trip, member, "충전기", "안경");
            db.update(
                "insert into ai_preference(user_id,channel,enabled,notice_version) values(?,'PHOTO',true,1)",
                user);
            db.update("update member set confirmed_at=now() where id=?", member);
          }
          System.out.printf("QA %d / %d = %s%n", code, i, TripFixtures.publicId(trip));
        }
      }
      fake.respondWith(
          """
 {"rows":[{"name":"충전기","quantity":1,"uncertain":false},{"name":"안경","quantity":1,"uncertain":false},{"name":"수건","quantity":2,"uncertain":false},{"name":"카메라","quantity":null,"uncertain":true}]}
 """);
    };
  }

  private long join(JdbcTemplate db, TripFixtures f, long trip, long user, String name) {
    long member = f.member(trip, user, name, Instant.now());
    db.update(
        "update member set joined_at=now()-interval '5 days',initial_items_chosen_at=now() where id=?",
        member);
    db.update(
        "insert into member_baggage(member_id,no_flight,updated_at) values(?,true,now())", member);
    return member;
  }

  private void add(JdbcTemplate db, Catalog catalog, long trip, long member, String... names) {
    for (String name : names)
      db.update(
          """
 insert into item(trip_id,owner_member_id,category,name,catalog_item_id,quantity,weight_g,weight_estimated,location,visible,checked,version,registration_source,created_at,updated_at)
 values(?,?,'PERSONAL',?,?,1,100,false,'CABIN',false,false,0,'DIRECT',now(),now())
 """,
          trip,
          member,
          name,
          catalog.match(name).map(CatalogMatch::catalogItemId).orElse(null));
  }
}
