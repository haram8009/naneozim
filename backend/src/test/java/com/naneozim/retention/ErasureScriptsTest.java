package com.naneozim.retention;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 삭제 요청을 처리하는 운영 SQL(backend/ops, privacy-beta.md 삭제 요청 처리 순서). 운영자가 psql로 돌리는 그대로 한 트랜잭션에서 실행한다
@IntegrationTest
class ErasureScriptsTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(2_800_000_000L);

  /** 멤버를 가리키는 표. 새 표가 멤버를 가리키면 개인 삭제 스크립트에도 더해야 한다. */
  private static final List<String> MEMBER_TABLES =
      List.of("expense", "expense_share", "item", "member_baggage", "required_item_state", "trip");

  @Autowired JdbcTemplate jdbc;
  @Autowired MockMvc mvc;
  @Autowired PlatformTransactionManager transactions;

  TripFixtures fixtures;

  @BeforeEach
  void setUp() {
    fixtures = new TripFixtures(jdbc);
  }

  @Test
  void 개인_삭제는_나간_멤버의_짐과_수하물을_지우고_정산은_그대로_둔다() throws Exception {
    Room room = room();
    long otherTrip = fixtures.trip();
    long otherMember = fixtures.member(otherTrip, room.leaverUserId(), "하람", Instant.now());
    createRequest(room.leaverUserId(), otherTrip);
    String before = expenses(room);

    run("erase-member.sql", Map.of("naneozim.member_id", room.leaver(), "naneozim.dry_run", "off"));

    assertThat(count("item where owner_member_id = ?", room.leaver())).isZero();
    assertThat(count("required_item_state where member_id = ?", room.leaver())).isZero();
    assertThat(count("member_baggage where member_id = ?", room.leaver())).isZero();
    assertThat(count("item_create_request where member_id = ?", room.leaver())).isZero();
    assertThat(count("item_create_request where member_id = ?", room.stayer())).isOne();
    // 그 사람의 이 방 기록만 지운다. 다른 방과 다른 멤버의 기록은 남는다
    assertThat(createRequests(room.tripId())).isOne();
    assertThat(createRequests(otherTrip)).isOne();
    for (String table : DistributionFixture.tables(jdbc, List.of())) {
      assertThat(count("%s where member_id = ?".formatted(table), room.leaver())).isZero();
      assertThat(count("%s where member_id = ?".formatted(table), room.stayer())).isOne();
    }
    if (RecommendationFixture.present(jdbc)) {
      assertThat(count("item_recommendation where member_id = ?", room.leaver())).isZero();
      assertThat(count("item_recommendation where member_id = ?", room.stayer())).isOne();
    }
    assertThat(name(room.leaver())).isEqualTo("나간 멤버");
    // 남기는 멤버 행에는 언제 방을 쓰고 확정했는지도 남기지 않는다. joined_at은 비울 수 없어 나간 시각과 같게 둔다
    assertThat(
            jdbc.queryForMap(
                """
                select last_opened_at is null as opened, confirmed_at is null as confirmed,
                       initial_items_chosen_at is null as chosen, joined_at = left_at as joined
                from member where id = ?
                """,
                room.leaver()))
        .containsAllEntriesOf(
            Map.of("opened", true, "confirmed", true, "chosen", true, "joined", true));
    // 남은 멤버의 기록과 정산
    assertThat(count("item where owner_member_id = ?", room.stayer())).isEqualTo(1);
    assertThat(count("required_item_state where member_id = ?", room.stayer())).isEqualTo(1);
    assertThat(count("member_baggage where member_id = ?", room.stayer())).isEqualTo(1);
    assertThat(before).contains("\"하람\"");
    assertThat(expenses(room)).isEqualTo(before.replace("\"하람\"", "\"나간 멤버\""));
    // 같은 계정의 다른 방
    assertThat(name(otherMember)).isEqualTo("하람");
  }

  @Test
  void 지출이_가리키지_않는_나간_멤버는_행도_지운다() {
    Room room = room();
    long quiet =
        fixtures.member(
            room.tripId(), fixtures.user(KAKAO_IDS.incrementAndGet()), "조용", null, Instant.now());

    run("erase-member.sql", Map.of("naneozim.member_id", quiet, "naneozim.dry_run", "off"));

    assertThat(count("member where id = ?", quiet)).isZero();
  }

  @Test
  void 방에_남아_있는_멤버면_아무것도_지우지_않는다() {
    Room room = room();
    int rows = rows(room);

    assertThatThrownBy(
            () ->
                run(
                    "erase-member.sql",
                    Map.of("naneozim.member_id", room.stayer(), "naneozim.dry_run", "off")))
        .hasMessageContaining("나가지 않은 멤버");

    assertThat(rows(room)).isEqualTo(rows);
  }

  @Test
  // 확인 줄을 빠뜨려도 지우지 않는다. 지우려면 dry_run을 off로 직접 적는다
  void 기본은_확인만_하고_되돌린다() {
    Room room = room();
    int rows = rows(room);

    assertThatThrownBy(() -> run("erase-member.sql", Map.of("naneozim.member_id", room.leaver())))
        .hasMessageContaining("확인만 했다");
    assertThatThrownBy(
            () ->
                run(
                    "erase-trip.sql",
                    Map.of("naneozim.trip_public_id", TripFixtures.publicId(room.tripId()))))
        .hasMessageContaining("확인만 했다");

    assertThat(rows(room)).isEqualTo(rows);
  }

  @Test
  void 방_삭제는_그_방의_기록만_모두_지운다() {
    Room room = room();
    Room kept = room();
    int keptRows = rows(kept);

    run(
        "erase-trip.sql",
        Map.of(
            "naneozim.trip_public_id",
            TripFixtures.publicId(room.tripId()),
            "naneozim.dry_run",
            "off"));

    assertThat(rows(room)).isZero();
    assertThat(createRequests(room.tripId())).isZero();
    assertThat(createRequests(kept.tripId())).isEqualTo(2);
    assertThat(count("trip where id = ?", room.tripId())).isZero();
    assertThat(rows(kept)).isEqualTo(keptRows);
    assertThat(count("trip where id = ?", kept.tripId())).isEqualTo(1);
  }

  @Test
  void 확인_번호로_만든_방의_방장과_같은_계정의_멤버를_찾는다() {
    Room room = room();
    long check = fixtures.trip();
    long checkHost = fixtures.member(check, room.leaverUserId(), "확인 482913", Instant.now());
    jdbc.update("update trip set host_member_id = ? where id = ?", checkHost, check);
    long stranger = fixtures.trip();
    long strangerHost =
        fixtures.member(
            stranger, fixtures.user(KAKAO_IDS.incrementAndGet()), "확인111111", Instant.now());
    jdbc.update("update trip set host_member_id = ? where id = ?", strangerHost, stranger);
    String target = TripFixtures.publicId(room.tripId());

    // 숫자만 대조한다. 요청자가 앞에 글자를 붙이거나 띄어 써도 같은 번호다
    assertThat(find("482913", target))
        .containsExactly(
            Map.of(
                "member_id",
                room.leaver(),
                "left",
                true,
                "check_trip",
                TripFixtures.publicId(check)));
    assertThat(find("111111", target)).isEmpty();
    assertThat(find("000000", target)).isEmpty();
  }

  // 방장을 넘겨받은 사람의 계정으로 대조되지 않게, 멤버가 요청자 혼자인 확인 방만 인정한다
  @Test
  void 멤버가_둘인_확인_방은_인정하지_않는다() {
    Room room = room();
    long check = fixtures.trip();
    long checkHost = fixtures.member(check, room.leaverUserId(), "482913", Instant.now());
    fixtures.member(check, fixtures.user(KAKAO_IDS.incrementAndGet()), "손님", Instant.now());
    jdbc.update("update trip set host_member_id = ? where id = ?", checkHost, check);

    assertThat(find("482913", TripFixtures.publicId(room.tripId()))).isEmpty();
  }

  // 방을 만든 사람의 행이 개인 삭제로 지워지면 이름이 번호로 바뀐 채 방장을 넘겨받은 멤버만 남는다(#692)
  @Test
  void 만든_사람이_지워지고_넘겨받은_방장만_남은_방은_인정하지_않는다() {
    Room room = room();
    long check = fixtures.trip();
    jdbc.update(
        "update trip set created_at = created_at - interval '1 minute' where id = ?", check);
    long heir = fixtures.member(check, room.leaverUserId(), "확인 482913", Instant.now());
    jdbc.update("update trip set host_member_id = ? where id = ?", heir, check);

    assertThat(find("482913", TripFixtures.publicId(room.tripId()))).isEmpty();
  }

  // 여행지는 AI로 전송되므로 확인 번호를 받지 않는다(#692)
  @Test
  void 여행지에_적은_확인_번호는_인정하지_않는다() {
    Room room = room();
    long check = fixtures.trip();
    long checkHost = fixtures.member(check, room.leaverUserId(), "확인", Instant.now());
    jdbc.update(
        "update trip set destination = '확인 482913', host_member_id = ? where id = ?",
        checkHost,
        check);

    assertThat(find("482913", TripFixtures.publicId(room.tripId()))).isEmpty();
  }

  @Test
  void 멤버를_가리키는_표는_모두_개인_삭제_대상이다() {
    assertThat(
            jdbc.queryForList(
                """
                select distinct conrelid::regclass::text from pg_constraint
                where contype = 'f' and confrelid = 'member'::regclass
                """,
                String.class))
        .containsExactlyInAnyOrderElementsOf(
            DistributionFixture.tables(jdbc, RecommendationFixture.tables(jdbc, MEMBER_TABLES)));
  }

  /** 두 멤버의 방. 하람은 나갔고 지출을 함께 나눴다. 다른 멤버는 남아 있다. */
  private Room room() {
    long tripId = fixtures.trip();
    long leaverUser = fixtures.user(KAKAO_IDS.incrementAndGet());
    long stayerKakao = KAKAO_IDS.incrementAndGet();
    long stayerUser = fixtures.user(stayerKakao);
    long stayer = fixtures.member(tripId, stayerUser, "지우", Instant.now());
    long leaver = fixtures.member(tripId, leaverUser, "하람", Instant.now(), Instant.now());
    jdbc.update(
        "update member set joined_at = now() - interval '1 day', confirmed_at = now(),"
            + " initial_items_chosen_at = now() where id = ?",
        leaver);
    jdbc.update("update trip set host_member_id = ? where id = ?", stayer, tripId);
    long required =
        jdbc.queryForObject(
            """
            insert into item (trip_id, category, name, version, created_at, updated_at)
            values (?, 'REQUIRED', '여권', 0, now(), now()) returning id
            """,
            Long.class,
            tripId);
    for (long member : List.of(leaver, stayer)) {
      RecommendationFixture.insert(jdbc, member);
      DistributionFixture.insert(jdbc, member);
      jdbc.update(
          "insert into item_create_request (member_id, user_id, idempotency_key, request_hash)"
              + " select id, user_id, gen_random_uuid(), repeat('0', 64) from member where id = ?",
          member);
      createRequest(
          jdbc.queryForObject("select user_id from member where id = ?", Long.class, member),
          tripId);
      jdbc.update(
          """
          insert into item (trip_id, category, name, owner_member_id, quantity, weight_estimated,
                            visible, checked, version, created_at, updated_at)
          values (?, 'PERSONAL', '잠옷', ?, 1, false, false, false, 0, now(), now())
          """,
          tripId,
          member);
      jdbc.update(
          """
          insert into required_item_state
            (item_id, member_id, trip_id, quantity, weight_estimated, updated_at)
          values (?, ?, ?, 1, false, now())
          """,
          required,
          member,
          tripId);
      jdbc.update(
          "insert into member_baggage (member_id, no_flight, updated_at) values (?, true, now())",
          member);
    }
    long expense =
        jdbc.queryForObject(
            """
            insert into expense (trip_id, title, amount_won, payer_member_id, registered_by_member_id,
                                 idempotency_key, version, created_at, updated_at)
            values (?, '저녁', 30000, ?, ?, gen_random_uuid(), 0, now(), now()) returning id
            """,
            Long.class,
            tripId,
            leaver,
            stayer);
    for (long member : List.of(leaver, stayer)) {
      jdbc.update(
          "insert into expense_share (expense_id, member_id, trip_id) values (?, ?, ?)",
          expense,
          member,
          tripId);
    }
    return new Room(tripId, leaver, leaverUser, stayer, stayerKakao);
  }

  private void createRequest(long userId, long tripId) {
    jdbc.update(
        "insert into trip_create_request (user_id, idempotency_key, trip_id)"
            + " values (?, gen_random_uuid(), ?)",
        userId,
        tripId);
  }

  private int createRequests(long tripId) {
    return count("trip_create_request where trip_id = ?", tripId);
  }

  private record Room(long tripId, long leaver, long leaverUserId, long stayer, long stayerKakao) {}

  /** 운영자가 `psql --single-transaction -c "set local …" -f <스크립트>`로 돌리는 것과 같다. */
  private void run(String script, Map<String, ?> settings) {
    String sql = read(script);
    new TransactionTemplate(transactions)
        .executeWithoutResult(
            tx -> {
              settings.forEach(
                  (key, value) ->
                      jdbc.queryForObject(
                          "select set_config(?, ?, true)", String.class, key, value.toString()));
              jdbc.execute(sql);
            });
  }

  private List<Map<String, Object>> find(String code, String target) {
    String sql = read("find-requester.sql");
    return new TransactionTemplate(transactions)
        .execute(
            tx -> {
              jdbc.queryForObject(
                  "select set_config('naneozim.check_code', ?, true)", String.class, code);
              jdbc.queryForObject(
                  "select set_config('naneozim.trip_public_id', ?, true)", String.class, target);
              return jdbc.queryForList(sql);
            });
  }

  private static String read(String script) {
    try {
      return Files.readString(Path.of("ops", script), StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  private String expenses(Room room) throws Exception {
    Cookie session = Sessions.login(mvc, room.stayerKakao());
    return mvc.perform(
            get("/trips/{tripId}/expenses", TripFixtures.publicId(room.tripId())).cookie(session))
        .andReturn()
        .getResponse()
        .getContentAsString(StandardCharsets.UTF_8);
  }

  private int rows(Room room) {
    return count("member where trip_id = ?", room.tripId())
        + count("item where trip_id = ?", room.tripId())
        + count("required_item_state where trip_id = ?", room.tripId())
        + count(
            "member_baggage where member_id in (select id from member where trip_id = ?)",
            room.tripId())
        + count("expense where trip_id = ?", room.tripId())
        + count("expense_share where trip_id = ?", room.tripId());
  }

  private int count(String from, Object arg) {
    return jdbc.queryForObject("select count(*) from " + from, Integer.class, arg);
  }

  private String name(long memberId) {
    return jdbc.queryForObject("select name from member where id = ?", String.class, memberId);
  }
}
