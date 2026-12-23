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

  /** 열린 여행방. closedAt이 있으면 닫힌 방. 공개 ID는 {@link #publicId}로 내부 ID에서 바로 구한다. */
  public long trip(Instant closedAt) {
    return jdbc.queryForObject(
        """
        insert into trip (id, public_id, destination, route, start_date, end_date, closed_at,
                          created_at)
        select v, 't' || lpad(v::text, 11, '0'), '오사카', 'INTERNATIONAL', ?, ?, ?, now()
        from (select nextval('trip_seq') as v) seq
        returning id
        """,
        Long.class,
        LocalDate.of(2026, 12, 20),
        LocalDate.of(2026, 12, 23),
        utc(closedAt));
  }

  /**
   * {@link #trip}으로 넣은 방의 공개 ID(ADR 0009). 주소에는 이것을 쓴다. 실제 공개 ID는 무작위지만, 픽스처는 테스트가 내부 ID만 들고 있어도
   * 주소를 만들 수 있게 같은 모양(12자)의 정해진 값을 쓴다.
   */
  public static String publicId(long tripId) {
    return "t" + String.format("%011d", tripId);
  }

  /**
   * API로 만든 방을 픽스처 방처럼 쓴다. 응답의 공개 ID로 내부 ID를 찾고, 공개 ID를 {@link #publicId} 모양으로 바꿔 둔다. 응답이 공개 ID를
   * 준다는 것은 TripPublicIdApiTest가 본다.
   */
  public static long adopt(JdbcTemplate jdbc, String publicTripId) {
    long id =
        jdbc.queryForObject("select id from trip where public_id = ?", Long.class, publicTripId);
    jdbc.update("update trip set public_id = ? where id = ?", publicId(id), id);
    return id;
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

  /** 회원 탈퇴가 멤버 행에 남기는 상태(docs/plan/withdrawal.md 1장). 이미 나간 방이면 나간 때는 그대로 둔다. */
  public void withdraw(long memberId, Instant withdrawnAt) {
    jdbc.update(
        """
        update member set user_id = null, name = '탈퇴한 멤버', withdrawn_at = ?,
            left_at = coalesce(left_at, ?), confirmed_at = null, last_opened_at = null,
            initial_items_chosen_at = null
        where id = ?
        """,
        utc(withdrawnAt),
        utc(withdrawnAt),
        memberId);
  }

  private static OffsetDateTime utc(Instant instant) {
    return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
  }
}
