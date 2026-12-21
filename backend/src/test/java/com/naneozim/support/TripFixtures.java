package com.naneozim.support;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.JdbcTemplate;

/** 여행방 만들기·참여 API(PR 3 범위 밖) 없이 trip·member 행을 SQL로 넣는다. */
public final class TripFixtures {

  private final JdbcTemplate jdbc;

  public TripFixtures(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /** 카카오 사용자 ID로 app_user를 찾거나 만들고 id를 돌려준다. */
  public long user(long kakaoUserId) {
    jdbc.update(
        "insert into app_user (kakao_user_id, created_at) values (?, now()) on conflict do nothing",
        kakaoUserId);
    return jdbc.queryForObject(
        "select id from app_user where kakao_user_id = ?", Long.class, kakaoUserId);
  }

  public long trip() {
    return trip(null);
  }

  /** 열린 여행방. closedAt이 있으면 닫힌 방. */
  public long trip(Instant closedAt) {
    return jdbc.queryForObject(
        """
        insert into trip (destination, route, start_date, end_date, closed_at, created_at)
        values ('오사카', 'INTERNATIONAL', ?, ?, ?, now()) returning id
        """,
        Long.class,
        LocalDate.of(2026, 12, 20),
        LocalDate.of(2026, 12, 23),
        utc(closedAt));
  }

  public long member(long tripId, long userId, String name, Instant lastOpenedAt) {
    return member(tripId, userId, name, lastOpenedAt, null);
  }

  // joined_at은 운영의 Member 생성자처럼 JVM 시계로 찍는다. DB now()와 섞으면 두 시계 차이로 순서가 뒤집힌다(#257).
  public long member(long tripId, long userId, String name, Instant lastOpenedAt, Instant leftAt) {
    return jdbc.queryForObject(
        """
        insert into member (trip_id, user_id, name, joined_at, left_at, last_opened_at)
        values (?, ?, ?, ?, ?, ?) returning id
        """,
        Long.class,
        tripId,
        userId,
        name,
        utc(Instant.now()),
        utc(leftAt),
        utc(lastOpenedAt));
  }

  private static OffsetDateTime utc(Instant instant) {
    return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
  }
}
