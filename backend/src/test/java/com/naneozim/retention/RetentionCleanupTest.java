package com.naneozim.retention;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.retention.application.RetentionCleanup;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.config.CronTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 보관 기간이 지난 기록 정리(#394, privacy-beta.md 보관 기준). 합성 데이터의 시각을 옛날로 돌려 확인한다
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class RetentionCleanupTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(2_700_000_000L);
  private static final Duration YEAR = Duration.ofDays(366);

  /** 방 하나를 이루는 모든 표. 새 표가 방이나 멤버를 가리키면 정리에도 더해야 한다. */
  private static final List<String> ROOM_TABLES =
      List.of(
          "expense",
          "expense_share",
          "invite",
          "item",
          "member",
          "member_baggage",
          "required_item_state",
          "trip",
          "trip_create_request",
          "trip_recommendation");

  @Autowired RetentionCleanup cleanup;
  @Autowired JdbcTemplate jdbc;
  @Autowired MockMvc mvc;
  @Autowired PlatformTransactionManager transactions;
  @Autowired List<ScheduledTaskHolder> schedules;

  TripFixtures fixtures;
  List<String> roomTables;

  @BeforeEach
  void setUp() {
    fixtures = new TripFixtures(jdbc);
    roomTables =
        new ArrayList<>(
            DistributionFixture.tables(jdbc, RecommendationFixture.tables(jdbc, ROOM_TABLES)));
    // 표를 더하는 PR의 schema-compat이 이 테스트를 새 스키마에서도 돌린다(#749)
    if (jdbc.queryForObject(
        "select to_regclass('trip_create_request') is not null", Boolean.class)) {
      roomTables.add("trip_create_request");
    }
  }

  @Test
  void 닫힌_지_30일이_지난_방만_딸린_기록까지_지운다() {
    long userId = oldUser();
    long expired = room(userId, Duration.ofDays(31));
    long recent = room(userId, Duration.ofDays(29));
    long open = room(userId, Duration.ofDays(1));
    close(expired, Duration.ofDays(31));
    close(recent, Duration.ofDays(29));

    cleanup.run();

    assertThat(rowsOf(expired)).isZero();
    assertThat(rowsOf(recent)).isEqualTo(roomTables.size());
    assertThat(rowsOf(open)).isEqualTo(roomTables.size());
    assertThat(exists("app_user", userId)).isTrue();
  }

  // 멤버를 가리키는 FK가 없어 위 표 목록에 들지 않는다
  @Test
  void 지운_방의_짐_추가_재전송_기록만_지운다() {
    long userId = oldUser();
    long expired = room(userId, Duration.ofDays(31));
    long open = room(userId, Duration.ofDays(1));
    close(expired, Duration.ofDays(31));
    long gone = member(expired);
    long kept = member(open);

    cleanup.run();

    assertThat(createRequests(gone)).isZero();
    assertThat(createRequests(kept)).isOne();
  }

  private long member(long tripId) {
    return jdbc.queryForObject("select id from member where trip_id = ?", Long.class, tripId);
  }

  private int createRequests(long memberId) {
    return jdbc.queryForObject(
        "select count(*) from item_create_request where member_id = ?", Integer.class, memberId);
  }

  @Test
  void 마지막으로_쓴_날부터_1년이_지난_방만_지운다() {
    long expired = room(oldUser(), Duration.ofDays(367));
    long recent = room(oldUser(), Duration.ofDays(364));

    cleanup.run();

    assertThat(rowsOf(expired)).isZero();
    assertThat(rowsOf(recent)).isEqualTo(roomTables.size());
  }

  // 모의 방은 그 방의 모의 테스트가 끝난 날(마지막으로 쓴 날)부터 14일 보관한다(privacy-beta.md 보관 기준)
  @Test
  void 마지막으로_쓴_날부터_14일이_지난_모의_방만_지운다() {
    long expired = demo(room(oldUser(), Duration.ofDays(15)));
    long recent = demo(room(oldUser(), Duration.ofDays(13)));
    long real = room(oldUser(), Duration.ofDays(15));
    jdbc.update("update trip set beta_cohort = 'REAL' where id = ?", real);

    cleanup.run();

    assertThat(rowsOf(expired)).isZero();
    assertThat(rowsOf(recent)).isEqualTo(roomTables.size());
    assertThat(rowsOf(real)).isEqualTo(roomTables.size());
  }

  @Test
  void 닫힌_지_30일이_안_됐어도_14일_동안_안_쓴_모의_방은_지운다() {
    long tripId = demo(room(oldUser(), Duration.ofDays(20)));
    close(tripId, Duration.ofDays(20));

    cleanup.run();

    assertThat(rowsOf(tripId)).isZero();
  }

  @Test
  void 최근에_닫은_모의_방은_닫은_날부터_14일_동안_남긴다() {
    long tripId = demo(room(oldUser(), Duration.ofDays(20)));
    close(tripId, Duration.ofDays(1));

    cleanup.run();

    assertThat(rowsOf(tripId)).isEqualTo(roomTables.size());
  }

  // 모의 방도 실제 방과 같은 방법으로 쓴 날을 센다
  @ParameterizedTest
  @ValueSource(
      strings = {
        "update member set last_opened_at = now() where trip_id = ?",
        "update member set joined_at = now() where trip_id = ?",
        "update member set confirmed_at = now() where trip_id = ?",
        "update member set left_at = now() where trip_id = ?",
        "update member set initial_items_chosen_at = now() where trip_id = ?",
        "update item set updated_at = now() where trip_id = ?",
        "update required_item_state set updated_at = now() where trip_id = ?",
        "update expense set updated_at = now() where trip_id = ?",
        "update member_baggage set updated_at = now()"
            + " where member_id in (select id from member where trip_id = ?)"
      })
  void 최근에_열거나_고친_모의_방은_남긴다(String touch) {
    long tripId = demo(room(oldUser(), Duration.ofDays(30)));
    jdbc.update(touch, tripId);

    cleanup.run();

    assertThat(rowsOf(tripId)).isEqualTo(roomTables.size());
  }

  // 방문은 홈을 열 때만 기록된다. 다른 화면에서 고친 방도 쓰고 있는 방이다
  @ParameterizedTest
  @ValueSource(
      strings = {
        "update member set last_opened_at = now() where trip_id = ?",
        "update member set joined_at = now() where trip_id = ?",
        "update member set confirmed_at = now() where trip_id = ?",
        "update member set left_at = now() where trip_id = ?",
        "update member set initial_items_chosen_at = now() where trip_id = ?",
        "update item set updated_at = now() where trip_id = ?",
        "update required_item_state set updated_at = now() where trip_id = ?",
        "update expense set updated_at = now() where trip_id = ?",
        "update member_baggage set updated_at = now()"
            + " where member_id in (select id from member where trip_id = ?)"
      })
  void 최근에_열거나_고친_방은_남긴다(String touch) {
    long tripId = room(oldUser(), YEAR.plusDays(30));
    jdbc.update(touch, tripId);

    cleanup.run();

    assertThat(rowsOf(tripId)).isEqualTo(roomTables.size());
  }

  // 커밋 전의 수정은 정리에 보이지 않는다. 기다리면 다른 요청과 교착하므로 쓰는 중인 방은 건너뛰어야 한다
  @ParameterizedTest
  @ValueSource(
      strings = {
        "update member set last_opened_at = now() where trip_id = ?",
        "update item set updated_at = now() where trip_id = ?",
        "update required_item_state set updated_at = now() where trip_id = ?",
        "update expense set updated_at = now() where trip_id = ?",
        "update member_baggage set updated_at = now()"
            + " where member_id in (select id from member where trip_id = ?)",
        "insert into invite (trip_id, token, created_at, revoked_at)"
            + " select id, 'busy-' || id, now(), now() from trip where id = ?"
      })
  void 누가_쓰는_중인_방은_기다리지_않고_남긴다(String write) {
    long tripId = room(oldUser(), YEAR.plusDays(30));

    new TransactionTemplate(transactions)
        .executeWithoutResult(
            tx -> {
              jdbc.update(write, tripId);
              assertThat(CompletableFuture.runAsync(cleanup::run))
                  .succeedsWithin(Duration.ofSeconds(5));
            });

    assertThat(exists("trip", tripId)).isTrue();
    assertThat(rowsOf(tripId)).isGreaterThanOrEqualTo(roomTables.size());
  }

  @Test
  void 한_방을_지우지_못해도_나머지를_지운다() {
    long blocked = room(oldUser(), YEAR.plusDays(60));
    long next = room(oldUser(), YEAR.plusDays(30));
    jdbc.execute(
        "create function block_delete() returns trigger language plpgsql as"
            + " $$ begin raise exception 'blocked'; end $$");
    jdbc.execute(
        "create trigger block_delete before delete on trip for each row when (old.id = "
            + blocked
            + ") execute function block_delete()");
    try {
      cleanup.run();
    } finally {
      jdbc.execute("drop trigger block_delete on trip");
      jdbc.execute("drop function block_delete()");
    }

    assertThat(rowsOf(blocked)).isEqualTo(roomTables.size());
    assertThat(rowsOf(next)).isZero();
  }

  @Test
  void 계정을_지우지_못해도_AI_생성_결과를_지우고_번호를_로그에_남기지_않는다(CapturedOutput output) {
    long blocked = oldUser();
    suggestion("정리격리", 91);
    jdbc.execute(
        "create function block_delete() returns trigger language plpgsql as"
            + " $$ begin raise exception 'blocked user %', old.id; end $$");
    jdbc.execute(
        "create trigger block_delete before delete on app_user for each row when (old.id = "
            + blocked
            + ") execute function block_delete()");
    try {
      cleanup.run();
    } finally {
      jdbc.execute("drop trigger block_delete on app_user");
      jdbc.execute("drop function block_delete()");
    }

    assertThat(
            jdbc.queryForObject(
                "select count(*) from catalog_suggestion where name_key = '정리격리'", Integer.class))
        .isZero();
    assertThat(output).contains("보관 기간 정리").doesNotContain("blocked user");
  }

  @Test
  void 남은_방도_살아_있는_세션도_없는_계정만_지운다() throws Exception {
    long gone = oldUser();
    // 저장한 짐이 있어도 계정 삭제가 막히지 않고 함께 지워진다(S28)
    jdbc.update(
        "insert into favorite_item (user_id, name, identity_key, quantity, weight_estimated)"
            + " values (?, '정리 머그', 'n:정리머그', 1, false)",
        gone);
    long inRoom = oldUser();
    room(inRoom, Duration.ofDays(1));
    long loggedIn = loggedInUser();
    long sessionExpired = loggedInUser();
    jdbc.update(
        "update spring_session set expiry_time = ? where principal_name = ?",
        Instant.now().minusSeconds(60).toEpochMilli(),
        "LoginUser[userId=" + sessionExpired + "]");
    long justCreated = fixtures.user(KAKAO_IDS.incrementAndGet());

    cleanup.run();

    assertThat(exists("app_user", gone)).isFalse();
    assertThat(exists("app_user", sessionExpired)).isFalse();
    assertThat(exists("app_user", inRoom)).isTrue();
    assertThat(exists("app_user", loggedIn)).isTrue();
    assertThat(exists("app_user", justCreated)).isTrue();
  }

  @Test
  void 만든_지_90일이_지난_AI_생성_결과만_지우고_검토한_데이터는_남긴다() {
    profile("정리옛날", "GENERATED", null, 91);
    profile("정리최근", "GENERATED", null, 89);
    profile("정리검토", "GENERATED", "2026-01-01", 91);
    profile("정리기본", "SEEDED", null, 91);
    suggestion("정리옛날", 91);
    suggestion("정리최근", 89);

    cleanup.run();

    assertThat(
            jdbc.queryForList(
                "select destination_key from destination_profile where destination_key like '정리%'",
                String.class))
        .containsExactlyInAnyOrder("정리최근", "정리검토", "정리기본");
    assertThat(
            jdbc.queryForList(
                "select name_key from catalog_suggestion where name_key like '정리%'", String.class))
        .containsExactly("정리최근");
  }

  @Test
  void 매일_새벽_4시_30분에_한_번_돈다() {
    assertThat(
            schedules.stream()
                .flatMap(holder -> holder.getScheduledTasks().stream())
                .map(task -> task.getTask())
                .filter(task -> task.toString().contains("RetentionCleanup"))
                .map(task -> ((CronTask) task).getExpression()))
        .containsExactly("0 30 4 * * *");
  }

  @Test
  void 방이나_멤버를_가리키는_표는_모두_정리_대상이다() {
    assertThat(
            jdbc.queryForList(
                """
                select distinct conrelid::regclass::text from pg_constraint
                where contype = 'f'
                  and confrelid in ('trip'::regclass, 'member'::regclass, 'item'::regclass,
                                    'expense'::regclass)
                """,
                String.class))
        .containsExactlyInAnyOrderElementsOf(roomTables);
  }

  /** 모든 표에 한 행씩 있는 방. 기록의 시각은 모두 age만큼 옛날이다. */
  private long room(long userId, Duration age) {
    OffsetDateTime at = ago(age);
    long tripId = fixtures.trip();
    long memberId = fixtures.member(tripId, userId, "하람", at.toInstant());
    RecommendationFixture.insert(jdbc, memberId);
    DistributionFixture.insert(jdbc, memberId);
    jdbc.update("update member set joined_at = ? where id = ?", at, memberId);
    jdbc.update(
        "update trip set created_at = ?, host_member_id = ? where id = ?", at, memberId, tripId);
    jdbc.update(
        "insert into invite (trip_id, token, created_at) values (?, ?, ?)",
        tripId,
        "retention-" + tripId,
        at);
    jdbc.update(
        "insert into trip_recommendation (trip_id, status, tags) values (?, 'OFF', '{}')", tripId);
    if (roomTables.contains("trip_create_request")) {
      jdbc.update(
          "insert into trip_create_request (user_id, idempotency_key, trip_id)"
              + " values (?, gen_random_uuid(), ?)",
          userId,
          tripId);
    }
    jdbc.update(
        "insert into trip_create_request (user_id, idempotency_key, trip_id)"
            + " values (?, gen_random_uuid(), ?)",
        userId,
        tripId);
    jdbc.update(
        "insert into member_baggage (member_id, no_flight, updated_at) values (?, true, ?)",
        memberId,
        at);
    long itemId =
        jdbc.queryForObject(
            """
            insert into item (trip_id, category, name, version, created_at, updated_at)
            values (?, 'REQUIRED', '여권', 0, ?, ?) returning id
            """,
            Long.class,
            tripId,
            at,
            at);
    jdbc.update(
        """
        insert into item_create_request (member_id, user_id, idempotency_key, request_hash, item_id)
        values (?, ?, gen_random_uuid(), repeat('0', 64), ?)
        """,
        memberId,
        userId,
        itemId);
    jdbc.update(
        """
        insert into required_item_state
          (item_id, member_id, trip_id, quantity, weight_estimated, updated_at)
        values (?, ?, ?, 1, false, ?)
        """,
        itemId,
        memberId,
        tripId,
        at);
    long expenseId =
        jdbc.queryForObject(
            """
            insert into expense (trip_id, title, amount_won, payer_member_id,
                                 registered_by_member_id, idempotency_key, version, created_at,
                                 updated_at)
            values (?, '저녁', 1000, ?, ?, gen_random_uuid(), 0, ?, ?) returning id
            """,
            Long.class,
            tripId,
            memberId,
            memberId,
            at,
            at);
    jdbc.update(
        "insert into expense_share (expense_id, member_id, trip_id) values (?, ?, ?)",
        expenseId,
        memberId,
        tripId);
    return tripId;
  }

  private long demo(long tripId) {
    jdbc.update("update trip set beta_cohort = 'DEMO' where id = ?", tripId);
    return tripId;
  }

  private void close(long tripId, Duration age) {
    jdbc.update("update trip set closed_at = ? where id = ?", ago(age), tripId);
  }

  private int rowsOf(long tripId) {
    int rows = 0;
    for (String table : roomTables) {
      String where =
          switch (table) {
            case "trip" -> "id = ?";
            case "member_baggage",
                    "item_recommendation",
                    "distribution_requests",
                    "distribution_receipt" ->
                "member_id in (select id from member where trip_id = ?)";
            default -> "trip_id = ?";
          };
      rows +=
          jdbc.queryForObject(
              "select count(*) from " + table + " where " + where, Integer.class, tripId);
    }
    return rows;
  }

  private long oldUser() {
    long userId = fixtures.user(KAKAO_IDS.incrementAndGet());
    makeOld(userId);
    return userId;
  }

  /** 실제 로그인으로 만든 세션. 세션의 principal_name 모양이 바뀌면 여기서 드러난다. */
  private long loggedInUser() throws Exception {
    long kakaoId = KAKAO_IDS.incrementAndGet();
    Sessions.login(mvc, kakaoId);
    long userId = fixtures.user(kakaoId);
    makeOld(userId);
    return userId;
  }

  private void makeOld(long userId) {
    jdbc.update("update app_user set created_at = ? where id = ?", ago(YEAR), userId);
  }

  private boolean exists(String table, long id) {
    return jdbc.queryForObject(
        "select exists (select 1 from " + table + " where id = ?)", Boolean.class, id);
  }

  private void profile(String key, String source, String reviewedAt, int days) {
    jdbc.update(
        """
        insert into destination_profile (destination_key, route, start_month, tag_version, known,
                                         tags, source, reviewed_at, created_at)
        values (?, 'DOMESTIC', 1, 1, false, '{}', ?, cast(? as date), ?)
        on conflict on constraint destination_profile_pk
          do update set created_at = excluded.created_at
        """,
        key,
        source,
        reviewedAt,
        ago(Duration.ofDays(days)));
  }

  private void suggestion(String key, int days) {
    jdbc.update(
        """
        insert into catalog_suggestion (name_key, catalog_version, prompt_version,
                                        catalog_item_ids, created_at)
        values (?, 1, 1, '{}', ?)
        """,
        key,
        ago(Duration.ofDays(days)));
  }

  private static OffsetDateTime ago(Duration age) {
    return Instant.now().minus(age).atOffset(ZoneOffset.UTC);
  }
}
