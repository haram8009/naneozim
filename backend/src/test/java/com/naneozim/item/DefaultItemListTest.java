package com.naneozim.item;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.naneozim.item.application.DefaultItemList;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.TripFixtures;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

// 기본 목록 만들기(S5, NT14). 방 만들기(#22)와 참여(#24)가 이 서비스를 부른다
@IntegrationTest
class DefaultItemListTest {

  @Autowired DefaultItemList defaults;
  @Autowired JdbcTemplate jdbc;
  @Autowired TransactionTemplate tx;

  TripFixtures fixtures;

  @BeforeEach
  void setUp() {
    fixtures = new TripFixtures(jdbc);
  }

  @Test
  @DisplayName("NT14 국제 방(3박)을 만들면 공용 5·필수 3·개인 11개가 예상 무게와 함께 생기고 여권이 필수다")
  void 국제_방의_기본_목록() {
    long trip = fixtures.trip(); // 오사카, 국제, 12/20~12/23
    long host = member(trip, "하람");

    defaults.createForTrip(trip, host);

    assertThat(count(trip, "SHARED")).isEqualTo(5);
    assertThat(count(trip, "REQUIRED")).isEqualTo(3);
    assertThat(personal(host)).hasSize(11);
    assertThat(names(trip, "REQUIRED")).containsExactlyInAnyOrder("여권", "휴대폰 충전기", "지갑");
    assertThat(states(host)).hasSize(3);
    assertThat(personal(host)).containsEntry("상의", 3).containsEntry("하의", 1);
    assertThat(
            jdbc.queryForObject(
                """
                select count(*) from item where trip_id = ? and category <> 'REQUIRED'
                  and (weight_g is null or not weight_estimated or catalog_item_id is null
                       or location <> 'CHECKED' or checked)
                """,
                Integer.class,
                trip))
        .as("공용·개인 짐은 모두 품목과 이어지고 예상 무게, 위탁, 체크 안 함")
        .isZero();
  }

  @Test
  @DisplayName("NT14 국내 당일치기 방도 15개가 생기고 상의·속옷·양말은 없다")
  void 국내_당일치기_기본_목록() {
    long trip = trip("DOMESTIC", LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 20));
    long host = member(trip, "하람");

    defaults.createForTrip(trip, host);

    assertThat(count(trip, "SHARED") + count(trip, "REQUIRED") + personal(host).size())
        .isEqualTo(15);
    assertThat(names(trip, "REQUIRED")).contains("신분증").doesNotContain("여권");
    assertThat(personal(host)).doesNotContainKeys("상의", "속옷", "양말");
  }

  @Test
  void 여권과_지갑은_몸에_지니고_충전기는_위탁이다() {
    long trip = fixtures.trip();
    long host = member(trip, "하람");

    defaults.createForTrip(trip, host);
    long joined = member(trip, "민지");
    tx.executeWithoutResult(s -> defaults.createRequiredStates(trip, joined));

    Map<String, String> expected = Map.of("여권", "ON_BODY", "지갑", "ON_BODY", "휴대폰 충전기", "CHECKED");
    assertThat(requiredLocations(host)).isEqualTo(expected);
    assertThat(requiredLocations(joined)).isEqualTo(expected);
  }

  @Test
  void 국내_신분증은_위탁_허용량이_0kg이어도_몸에_지니고_충전기만_기내로_바뀐다() {
    long trip = trip("DOMESTIC", LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 21));
    defaults.createForTrip(trip, member(trip, "하람"));
    long joined = member(trip, "민지");
    jdbc.update(
        """
        insert into member_baggage (member_id, no_flight, cabin_allowance_g, checked_allowance_g,
                                    updated_at)
        values (?, false, 7000, 0, now())
        """,
        joined);

    tx.executeWithoutResult(s -> defaults.createRequiredStates(trip, joined));

    assertThat(requiredLocations(joined))
        .isEqualTo(Map.of("신분증", "ON_BODY", "지갑", "ON_BODY", "휴대폰 충전기", "CABIN"));
  }

  private Map<String, String> requiredLocations(long member) {
    return jdbc
        .queryForList(
            """
            select i.name, s.location from required_item_state s
            join item i on i.id = s.item_id where s.member_id = ?
            """,
            member)
        .stream()
        .collect(
            java.util.stream.Collectors.toMap(
                row -> (String) row.get("name"), row -> (String) row.get("location")));
  }

  @Test
  void 참여한_멤버는_필수_짐_값과_개인_기본_목록을_받고_공용_짐은_늘지_않는다() {
    long trip = fixtures.trip();
    long host = member(trip, "하람");
    defaults.createForTrip(trip, host);

    long joined = member(trip, "민지");
    tx.executeWithoutResult(s -> defaults.createForNewMember(trip, joined));

    assertThat(count(trip, "SHARED")).isEqualTo(5);
    assertThat(count(trip, "REQUIRED")).isEqualTo(3);
    assertThat(states(joined)).hasSize(3);
    assertThat(personal(joined)).hasSize(11);
    assertThat(personal(host)).hasSize(11);
  }

  @Test
  void 기본_목록_밖에서_추가된_필수_짐도_참여한_멤버에게_생긴다() {
    long trip = fixtures.trip();
    long host = member(trip, "하람");
    defaults.createForTrip(trip, host);
    jdbc.update(
        """
        insert into item (trip_id, category, name, version, created_at, updated_at)
        values (?, 'REQUIRED', '할머니 부적', 0, now(), now())
        """,
        trip);

    long joined = member(trip, "민지");
    tx.executeWithoutResult(s -> defaults.createForNewMember(trip, joined));

    assertThat(states(joined)).hasSize(4);
    Map<String, Object> charm =
        jdbc.queryForMap(
            """
            select s.quantity, s.weight_g, s.weight_estimated, s.checked from required_item_state s
            join item i on i.id = s.item_id where s.member_id = ? and i.name = '할머니 부적'
            """,
            joined);
    assertThat(charm)
        .containsEntry("quantity", 1)
        .containsEntry("weight_g", null)
        .containsEntry("weight_estimated", false)
        .containsEntry("checked", false);
  }

  @Test
  void 이미_있는_필수_짐_값과_체크는_덮어쓰지_않는다() {
    long trip = fixtures.trip();
    long host = member(trip, "하람");
    defaults.createForTrip(trip, host);
    jdbc.update(
        "update required_item_state set checked = true, quantity = 2 where member_id = ?", host);

    tx.executeWithoutResult(s -> defaults.createRequiredStates(trip, host));

    assertThat(
            jdbc.queryForObject(
                "select count(*) from required_item_state where member_id = ? and checked and quantity = 2",
                Integer.class,
                host))
        .isEqualTo(3);
  }

  @Test
  void 숙소_유형별_틀은_12월_18일에는_쓰지_않는다() {
    jdbc.update(
        """
        insert into packing_template (lodging_type, category, catalog_item_id, base_quantity,
                                      per_night_quantity, sort_order)
        select 'CAMPING', 'SHARED', id, 1, 0, 999 from catalog_item where name = '휴대용 버너'
        """);
    try {
      long trip = fixtures.trip();
      defaults.createForTrip(trip, member(trip, "하람"));

      assertThat(names(trip, "SHARED")).doesNotContain("휴대용 버너");
    } finally {
      jdbc.update("delete from packing_template where lodging_type = 'CAMPING'");
    }
  }

  @Test
  void 필수_짐_값을_만들_때는_trip_행을_잠가_다른_잠금이_끝날_때까지_기다린다() throws Exception {
    long trip = fixtures.trip();
    long host = member(trip, "하람");
    defaults.createForTrip(trip, host);
    long joined = member(trip, "민지");
    java.util.concurrent.CountDownLatch locked = new java.util.concurrent.CountDownLatch(1);
    java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
    java.util.concurrent.ExecutorService pool =
        java.util.concurrent.Executors.newFixedThreadPool(2);
    try {
      // 다른 요청(예: 필수 짐 추가)이 trip 행을 잠그고 있다
      java.util.concurrent.Future<?> holder =
          pool.submit(
              () ->
                  tx.executeWithoutResult(
                      s -> {
                        jdbc.queryForObject(
                            "select id from trip where id = ? for update", Long.class, trip);
                        locked.countDown();
                        await(release);
                      }));
      locked.await();
      java.util.concurrent.Future<?> join =
          pool.submit(
              () -> tx.executeWithoutResult(s -> defaults.createRequiredStates(trip, joined)));

      Thread.sleep(500);
      assertThat(join.isDone()).as("잠금이 풀리기 전에는 끝나지 않는다").isFalse();
      release.countDown();
      holder.get(10, java.util.concurrent.TimeUnit.SECONDS);
      join.get(10, java.util.concurrent.TimeUnit.SECONDS);
      assertThat(states(joined)).hasSize(3);
    } finally {
      release.countDown();
      pool.shutdownNow();
    }
  }

  private static void await(java.util.concurrent.CountDownLatch latch) {
    try {
      latch.await();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  @Test
  void 참여_쪽_메서드는_trip을_잠근_트랜잭션_밖에서_부르면_거부한다() {
    long trip = fixtures.trip();
    long host = member(trip, "하람");

    assertThatThrownBy(() -> defaults.createForNewMember(trip, host))
        .isInstanceOf(IllegalTransactionStateException.class);
    assertThatThrownBy(() -> defaults.createRequiredStates(trip, host))
        .isInstanceOf(IllegalTransactionStateException.class);
  }

  private long member(long trip, String name) {
    return fixtures.member(
        trip, fixtures.user(20_000 + trip * 10 + (name.equals("하람") ? 1 : 2)), name, null);
  }

  private long trip(String route, LocalDate start, LocalDate end) {
    return jdbc.queryForObject(
        """
        insert into trip (public_id, destination, route, start_date, end_date, created_at)
        values (substr(md5(random()::text), 1, 12), '제주', ?, ?, ?, now()) returning id
        """,
        Long.class,
        route,
        start,
        end);
  }

  private int count(long trip, String category) {
    return jdbc.queryForObject(
        "select count(*) from item where trip_id = ? and category = ?",
        Integer.class,
        trip,
        category);
  }

  private List<String> names(long trip, String category) {
    return jdbc.queryForList(
        "select name from item where trip_id = ? and category = ? order by id",
        String.class,
        trip,
        category);
  }

  /** 개인 짐 이름 → 수량. */
  private Map<String, Integer> personal(long member) {
    Map<String, Integer> result = new java.util.HashMap<>();
    jdbc.query(
        "select name, quantity from item where owner_member_id = ?",
        rs -> {
          result.put(rs.getString(1), rs.getInt(2));
        },
        member);
    return result;
  }

  private List<Long> states(long member) {
    return jdbc.queryForList(
        "select item_id from required_item_state where member_id = ?", Long.class, member);
  }
}
