package com.naneozim.withdrawal;

import static com.naneozim.support.TripFixtures.publicId;
import static com.naneozim.withdrawal.WithdrawalScene.id;
import static com.naneozim.withdrawal.WithdrawalScene.ok;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.retention.application.RetentionCleanup;
import com.naneozim.support.Concurrent;
import com.naneozim.support.FakeKakaoClient;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.LockWaits;
import com.naneozim.withdrawal.WithdrawalScene.Person;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 회원 탈퇴와 겹친 요청(#470, docs/plan/withdrawal.md 동시 요청). 앞쪽은 잠금 앞에 서는 순서를 정해 한 가지 겹침을 재현하고, 뒤쪽은 20회씩
 * 한꺼번에 보낸다. 교착이 나면 PostgreSQL이 한쪽을 끊어 500이 되므로 500이 없으면 교착도 없다.
 */
@IntegrationTest
class WithdrawRaceApiTest {

  private static final int ROUNDS = 20;

  /** 방장이 탈퇴한 멤버인 방. 같은 DB를 쓰는 다른 테스트의 방도 세므로 겹치기 전후를 비교한다. */
  private static final String WITHDRAWN_HOST =
      "trip t join member m on m.id = t.host_member_id where m.withdrawn_at is not null";

  /** 탈퇴한 멤버만 남았는데 닫히지 않은 방. */
  private static final String OPEN_BUT_EMPTY =
      """
      trip t where t.closed_at is null
        and exists (select 1 from member m where m.trip_id = t.id and m.withdrawn_at is not null)
        and not exists (select 1 from member m where m.trip_id = t.id and m.left_at is null)
      """;

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired DataSource dataSource;
  @Autowired RetentionCleanup cleanup;
  @Autowired FakeKakaoClient kakao;

  WithdrawalScene scene;
  Person haram;
  Person minji;

  @BeforeEach
  void setUp() throws Exception {
    kakao.reset();
    scene = new WithdrawalScene(mvc, jdbc);
    haram = scene.person();
    minji = scene.person();
  }

  @Test
  void 두_기기에서_겹쳐_탈퇴하면_늦은_쪽도_204다() throws Exception {
    Person laptop = scene.login(minji.kakaoId());

    List<MockHttpServletResponse> responses =
        inOrder(
            "select id from app_user where id = " + minji.userId() + " for update",
            List.of(() -> scene.withdraw(minji), () -> scene.withdraw(laptop)));

    assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsExactly(204, 204);
    assertThat(scene.count("app_user where id = ?", minji.userId())).isZero();
  }

  @Test
  void 계정을_잠그기를_기다리는_사이_참여한_방에서도_나간다() throws Exception {
    long trip = scene.trip(haram, "하람");
    ExecutorService pool = Executors.newSingleThreadExecutor();
    try (Connection joining = dataSource.getConnection()) {
      joining.setAutoCommit(false);
      try {
        // 참여(TripJoin)와 같은 순서: 계정을 FOR SHARE로 잠그고 멤버를 넣는다
        LockWaits.run(
            joining, "select id from app_user where id = " + minji.userId() + " for share");
        Future<MockHttpServletResponse> withdrawal = pool.submit(() -> scene.withdraw(minji));
        LockWaits.await(jdbc, 1);
        LockWaits.run(
            joining,
            "insert into member (trip_id, user_id, name, joined_at) values (%d, %d, '민지', now())"
                .formatted(trip, minji.userId()));
        joining.commit();
        assertThat(withdrawal.get(20, TimeUnit.SECONDS).getStatus()).isEqualTo(204);
      } finally {
        joining.rollback();
      }
    } finally {
      pool.shutdownNow();
    }

    assertThat(scene.count("member where trip_id = ? and name = '민지'", trip)).isZero();
    assertThat(
            scene.count(
                "member where trip_id = ? and left_at is not null and withdrawn_at is not null",
                trip))
        .isEqualTo(1);
  }

  @Test
  @DisplayName("NT114 먼저 시작했어도 늦게 끝난 사람이 뒤 번호다")
  void 번호는_끝난_순서다() throws Exception {
    long first = scene.trip(haram, "하람");
    Person junho = scene.person();
    long shared = scene.trip(junho, "준호");
    long h = scene.join(haram, shared, "하람");
    long m = scene.join(minji, shared, "민지");
    ExecutorService pool = Executors.newSingleThreadExecutor();
    try (Connection blocker = dataSource.getConnection()) {
      blocker.setAutoCommit(false);
      try {
        // 하람은 트랜잭션을 먼저 시작하고 번호가 앞선 방에서 기다린다. 그 사이 민지의 탈퇴가 끝난다
        LockWaits.run(blocker, "select id from trip where id = " + first + " for update");
        Future<MockHttpServletResponse> early = pool.submit(() -> scene.withdraw(haram));
        LockWaits.await(jdbc, 1);
        assertThat(scene.withdraw(minji).getStatus()).isEqualTo(204);
        blocker.rollback();
        assertThat(early.get(20, TimeUnit.SECONDS).getStatus()).isEqualTo(204);
      } finally {
        blocker.rollback();
      }
    } finally {
      pool.shutdownNow();
    }

    assertThat(
            jdbc.queryForList(
                "select id from member where trip_id = ? and withdrawn_at is not null"
                    + " order by withdrawn_at, id",
                Long.class,
                shared))
        .containsExactly(m, h);
  }

  @Test
  void 개인_짐_수정과_겹쳐도_교착하지_않는다() throws Exception {
    long trip = scene.trip(minji, "민지");
    long book = id(scene.addPersonal(minji, trip, "책"), "$.id");

    // 탈퇴가 멤버 행 앞에 먼저 서고, 다른 기기의 수정이 짐 행을 잡은 채 그 뒤에 선다
    List<MockHttpServletResponse> responses =
        inOrder(
            "select id from member where id = " + scene.memberId(minji, trip) + " for update",
            List.of(() -> scene.withdraw(minji), () -> changeQuantity(minji, trip, book)));

    assertThat(responses.get(0).getStatus()).isEqualTo(204);
    expectNotFound(responses.get(1), "ITEM_NOT_FOUND");
    assertThat(scene.count("item where id = ?", book)).isZero();
  }

  @Test
  void 필수_짐_수정이_탈퇴를_기다리면_500이_아니라_404다() throws Exception {
    long trip = scene.trip(haram, "하람");
    long member = scene.join(minji, trip, "민지");
    long passport = required(minji, trip);

    List<MockHttpServletResponse> responses =
        inOrder(
            "select id from member where id = " + member + " for update",
            List.of(() -> scene.withdraw(minji), () -> changeQuantity(minji, trip, passport)));

    assertThat(responses.get(0).getStatus()).isEqualTo(204);
    expectNotFound(responses.get(1));
    assertThat(scene.count("required_item_state where member_id = ?", member)).isZero();
  }

  @Test
  void 필수_짐_체크가_탈퇴를_기다리면_500이_아니라_404다() throws Exception {
    long trip = scene.trip(haram, "하람");
    long member = scene.join(minji, trip, "민지");
    long passport = required(minji, trip);

    List<MockHttpServletResponse> responses =
        inOrder(
            "select item_id from required_item_state where member_id = " + member + " for update",
            List.of(() -> scene.withdraw(minji), () -> scene.check(minji, trip, passport)));

    assertThat(responses.get(0).getStatus()).isEqualTo(204);
    expectNotFound(responses.get(1));
    assertThat(scene.count("required_item_state where member_id = ?", member)).isZero();
  }

  @Test
  void 멱등키가_있는_공용_짐_추가가_탈퇴를_기다리면_짐을_만들지_않고_401이다() throws Exception {
    long trip = scene.trip(minji, "민지");
    long book = id(scene.addPersonal(minji, trip, "책"), "$.id");

    // 탈퇴가 계정과 여행방을 잡은 채 개인 짐 앞에 서고, 다른 기기의 추가가 계정을 기다린다(재전송 기록이 계정에 딸린다)
    List<MockHttpServletResponse> responses =
        inOrder(
            "select id from item where id = " + book + " for update",
            List.of(
                () -> scene.withdraw(minji),
                () -> scene.addItem(minji, trip, "{\"category\":\"SHARED\",\"name\":\"텐트\"}")));

    assertThat(responses.get(0).getStatus()).isEqualTo(204);
    assertThat(responses.get(1).getStatus()).isEqualTo(401);
    assertThat(scene.count("item where trip_id = ? and name = '텐트'", trip)).isZero();
  }

  @Test
  void 자주_챙기는_짐_추가가_탈퇴를_기다리면_짐을_만들지_않고_401이다() throws Exception {
    long trip = scene.trip(minji, "민지");
    long book = id(scene.addPersonal(minji, trip, "책"), "$.id");
    long mug = id(scene.saveFavorite(minji), "$.rows[0].item.id");

    List<MockHttpServletResponse> responses =
        inOrder(
            "select id from item where id = " + book + " for update",
            List.of(
                () -> scene.withdraw(minji),
                () ->
                    scene.send(
                        minji,
                        post("/trips/{t}/items/batch", publicId(trip)),
                        "{\"rows\":[{\"clientRowId\":\"a\",\"favoriteId\":" + mug + "}]}")));

    assertThat(responses.get(0).getStatus()).isEqualTo(204);
    assertThat(responses.get(1).getStatus()).isEqualTo(401);
    assertThat(scene.count("item where trip_id = ? and name = '합성 머그'", trip)).isZero();
  }

  @Test
  void 저장한_짐을_담은_처음_고르기가_탈퇴를_기다리면_짐을_만들지_않고_401이다() throws Exception {
    long trip = scene.trip(minji, "민지");
    long book = id(scene.addPersonal(minji, trip, "책"), "$.id");
    long mug = id(scene.saveFavorite(minji), "$.rows[0].item.id");

    List<MockHttpServletResponse> responses =
        inOrder(
            "select id from item where id = " + book + " for update",
            List.of(
                () -> scene.withdraw(minji),
                () ->
                    scene.send(
                        minji,
                        post("/trips/{t}/me/initial-items", publicId(trip)),
                        "{\"catalogItemIds\":[],\"favorites\":[{\"clientRowId\":\"a\",\"favoriteId\":"
                            + mug
                            + "}]}")));

    assertThat(responses.get(0).getStatus()).isEqualTo(204);
    assertThat(responses.get(1).getStatus()).isEqualTo(401);
    assertThat(scene.count("item where trip_id = ? and name = '합성 머그'", trip)).isZero();
  }

  @Test
  void 탈퇴하는_사람을_담당자로_공용_짐을_추가해도_교착하지_않는다() throws Exception {
    long trip = scene.trip(haram, "하람");
    long member = scene.join(minji, trip, "민지");
    long book = id(scene.addPersonal(minji, trip, "책"), "$.id");

    List<MockHttpServletResponse> responses =
        inOrder(
            "select id from item where id = " + book + " for update",
            List.of(
                () -> scene.withdraw(minji),
                () ->
                    scene.addItem(
                        haram,
                        trip,
                        "{\"category\":\"SHARED\",\"name\":\"텐트\",\"assigneeMemberId\":"
                            + member
                            + "}")));

    assertThat(responses.get(0).getStatus()).isEqualTo(204);
    assertThat(responses.get(1).getStatus()).isEqualTo(400);
    assertThat(scene.count("item where assignee_member_id = ?", member)).isZero();
  }

  @Test
  void 탈퇴하는_중에_로그인하면_기다렸다가_새_계정이_된다() throws Exception {
    ExecutorService pool = Executors.newSingleThreadExecutor();
    Person again;
    try (Connection withdrawal = dataSource.getConnection()) {
      withdrawal.setAutoCommit(false);
      try {
        LockWaits.run(
            withdrawal, "select id from app_user where id = " + minji.userId() + " for update");
        Future<Person> login = pool.submit(() -> scene.login(minji.kakaoId()));
        LockWaits.await(jdbc, 1);
        LockWaits.run(withdrawal, "delete from app_user where id = " + minji.userId());
        withdrawal.commit();
        again = login.get(20, TimeUnit.SECONDS);
      } finally {
        withdrawal.rollback();
      }
    } finally {
      pool.shutdownNow();
    }

    assertThat(again.userId()).isNotEqualTo(minji.userId());
    ok(scene.get(again, "/me"));
  }

  @Test
  void 같은_방_두_사람의_탈퇴와_방장_넘기기를_20회_겹쳐도_방장은_남은_한_명이다() throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      setUp();
      Person junho = scene.person();
      long trip = scene.trip(haram, "하람");
      long m = scene.join(minji, trip, "민지");
      long j = scene.join(junho, trip, "준호");
      // 두 사람이 다른 순서로 만난 방도 있어야 교착할 수 있다
      long second = scene.trip(minji, "민지");
      scene.join(haram, second, "하람");
      Person laptop = scene.login(haram.kakaoId());

      List<Integer> statuses =
          atOnce(
              () -> scene.withdraw(haram),
              () -> scene.withdraw(minji),
              () -> scene.withdraw(laptop),
              () -> scene.transferHost(haram, trip, m));

      assertThat(statuses.subList(0, 2)).contains(204).isSubsetOf(204, 401);
      assertThat(statuses).doesNotContain(500);
      assertThat(accounts(haram, minji)).isZero();
      assertThat(scene.host(trip)).isEqualTo(j);
      assertThat(scene.closed(trip)).isFalse();
      assertThat(scene.closed(second)).isTrue();
    }
  }

  @Test
  void 방_만들기_참여_로그인과_20회_겹쳐도_탈퇴한_사람의_자리가_남지_않는다() throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      setUp();
      long invited = scene.trip(haram, "하람");
      long left = scene.trip(haram, "하람");
      scene.join(minji, left, "민지");
      ok(scene.leave(minji, left));
      long hostless = scene.count(WITHDRAWN_HOST);
      long abandoned = scene.count(OPEN_BUT_EMPTY);

      List<Integer> statuses =
          atOnce(
              () -> scene.withdraw(minji),
              () -> scene.createTrip(minji, "민지"),
              () -> scene.joinTrip(minji, invited, "민지"),
              () -> scene.joinTrip(minji, left, "민지"),
              () -> scene.feedback(minji),
              () -> scene.get(minji, "/me"),
              () -> scene.get(scene.loginDuringWithdrawal(minji), "/me/trips"));

      assertThat(statuses.get(0)).isEqualTo(204);
      assertThat(statuses.subList(1, 5)).isSubsetOf(200, 201, 401);
      assertThat(statuses).doesNotContain(500);
      assertThat(scene.count("app_user where id = ?", minji.userId())).isZero();
      assertThat(scene.count("member where trip_id in (?, ?) and name = '민지'", invited, left))
          .isZero();
      assertThat(scene.count(WITHDRAWN_HOST)).isEqualTo(hostless);
      // 만들기가 먼저 끝났으면 그 방도 닫혀 있다
      assertThat(scene.count(OPEN_BUT_EMPTY)).isEqualTo(abandoned);
    }
  }

  @Test
  void 개인_기록_쓰기와_20회_겹쳐도_기록이_다시_생기지_않는다() throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      setUp();
      long trip = scene.trip(haram, "하람");
      long member = scene.join(minji, trip, "민지");
      long passport = required(minji, trip);
      long book = id(scene.addPersonal(minji, trip, "책"), "$.id");
      long hat = id(scene.addPersonal(minji, trip, "모자"), "$.id");

      List<Integer> statuses =
          atOnce(
              () -> scene.withdraw(minji),
              () -> scene.addPersonal(minji, trip, "새 책"),
              () -> scene.addItem(minji, trip, "{\"category\":\"REQUIRED\",\"name\":\"비자\"}"),
              () -> scene.saveBaggage(minji, trip),
              () -> scene.saveFavorite(minji),
              () -> changeQuantity(minji, trip, book),
              () -> scene.check(minji, trip, hat),
              () -> changeQuantity(minji, trip, passport),
              () -> scene.check(minji, trip, passport));

      assertThat(statuses.get(0)).isEqualTo(204);
      assertThat(statuses).doesNotContain(500);
      assertThat(scene.count("item where owner_member_id = ?", member)).isZero();
      assertThat(scene.count("required_item_state where member_id = ?", member)).isZero();
      assertThat(scene.count("member_baggage where member_id = ?", member)).isZero();
      assertThat(scene.count("favorite_item where user_id = ?", minji.userId())).isZero();
      assertThat(scene.count("item_create_request where member_id = ?", member)).isZero();
      // 겹친 요청이 끝나며 세션을 저장해도 지운 세션이 되살아나지 않는다
      assertThat(
              scene.count(
                  "spring_session where principal_name = ?",
                  "LoginUser[userId=" + minji.userId() + "]"))
          .isZero();
    }
  }

  @Test
  void 공용_짐_쓰기와_20회_겹쳐도_탈퇴한_사람이_담당자로_남지_않는다() throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      setUp();
      long trip = scene.trip(haram, "하람");
      long h = scene.memberId(haram, trip);
      long m = scene.join(minji, trip, "민지");
      long tent = scene.shared(haram, trip, "텐트", h);
      long stove = scene.shared(haram, trip, "버너", m);
      long chair = scene.shared(haram, trip, "의자", m);
      long lamp = scene.shared(haram, trip, "랜턴", h);

      List<Integer> statuses =
          atOnce(
              () -> scene.withdraw(minji),
              () -> assign(minji, trip, tent, m),
              () -> changeQuantity(minji, trip, stove),
              () -> scene.check(minji, trip, chair),
              () -> assign(haram, trip, lamp, m),
              () -> assign(haram, trip, chair, h));

      assertThat(statuses.get(0)).isEqualTo(204);
      assertThat(statuses.subList(1, 4)).isSubsetOf(200, 401, 403, 404, 409);
      assertThat(statuses.get(4)).isIn(200, 400);
      assertThat(statuses.get(5)).isIn(200, 409);
      assertThat(scene.count("item where assignee_member_id = ?", m)).isZero();
    }
  }

  @Test
  void 지출_등록과_20회_겹쳐도_등록된_금액은_맞고_차액_합계는_0이다() throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      setUp();
      long trip = scene.trip(haram, "하람");
      long h = scene.memberId(haram, trip);
      long m = scene.join(minji, trip, "민지");
      long tent = scene.shared(haram, trip, "텐트", m);
      long stove = scene.shared(haram, trip, "버너", m);

      List<Integer> statuses =
          atOnce(
              () -> scene.withdraw(minji),
              () -> scene.buy(minji, trip, tent, m, h, m),
              () -> scene.buy(haram, trip, stove, m, h, m),
              () -> scene.spend(minji, trip, 30_000, m, h, m),
              () -> scene.spend(haram, trip, 30_000, h, h, m));

      assertThat(statuses.get(0)).isEqualTo(204);
      assertThat(statuses).doesNotContain(500);
      long created = statuses.stream().filter(status -> status == 201).count();
      String expenses = ok(scene.get(haram, "/trips/" + publicId(trip) + "/expenses"));
      assertThat(((Number) JsonPath.read(expenses, "$.tripAmountWon")).longValue())
          .isEqualTo(created * 30_000);
      List<Integer> balances = JsonPath.read(expenses, "$.settlement.members[*].balanceWon");
      assertThat(balances.stream().mapToInt(Integer::intValue).sum()).isZero();
      assertThat(scene.count("item where assignee_member_id = ?", m)).isZero();
    }
  }

  @Test
  void 지출_수정_삭제와_20회_겹쳐도_차액_합계는_0이다() throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      setUp();
      long trip = scene.trip(haram, "하람");
      long h = scene.memberId(haram, trip);
      long m = scene.join(minji, trip, "민지");
      long hotel = id(scene.spend(haram, trip, 30_000, h, h), "$.id");
      long taxi = id(scene.spend(minji, trip, 20_000, m, h, m), "$.id");
      long dinner = id(scene.spend(haram, trip, 10_000, m, h, m), "$.id");

      List<Integer> statuses =
          atOnce(
              () -> scene.withdraw(minji),
              () -> editExpense(haram, trip, hotel, "\"shareMemberIds\":[" + h + "," + m + "]"),
              () -> editExpense(minji, trip, taxi, "\"amountWon\":50000"),
              () ->
                  scene.send(
                      haram, delete("/trips/{t}/expenses/{e}", publicId(trip), dinner), "{}"));

      assertThat(statuses.get(0)).isEqualTo(204);
      assertThat(statuses.get(1)).isIn(200, 400);
      assertThat(statuses.get(2)).isIn(200, 401, 404);
      assertThat(statuses.get(3)).isEqualTo(204);
      String expenses = ok(scene.get(haram, "/trips/" + publicId(trip) + "/expenses"));
      assertThat(((Number) JsonPath.read(expenses, "$.tripAmountWon")).longValue())
          .isEqualTo(30_000 + (statuses.get(2) == 200 ? 50_000 : 20_000));
      List<Integer> balances = JsonPath.read(expenses, "$.settlement.members[*].balanceWon");
      assertThat(balances.stream().mapToInt(Integer::intValue).sum()).isZero();
    }
  }

  @Test
  void 보관_기간_정리와_20회_겹쳐도_끝난다() throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      setUp();
      long expired = scene.trip(minji, "민지");
      long open = scene.trip(haram, "하람");
      scene.join(minji, open, "민지");
      ok(scene.addPersonal(minji, expired, "책"));
      ok(scene.leave(minji, expired));
      jdbc.update("update trip set closed_at = now() - interval '31 days' where id = ?", expired);

      List<Integer> statuses =
          Concurrent.atOnce(
              List.<Callable<Integer>>of(
                  () -> scene.withdraw(minji).getStatus(),
                  () -> {
                    cleanup.run();
                    return 0;
                  }));

      assertThat(statuses.get(0)).isEqualTo(204);
      assertThat(scene.count("app_user where id = ?", minji.userId())).isZero();
      assertThat(scene.count("member where trip_id in (?, ?) and name = '민지'", expired, open))
          .isZero();
      assertThat(scene.closed(open)).isFalse();
      // 탈퇴가 방을 잡고 있어 정리가 건너뛴 방은 다음에 지운다
      cleanup.run();
      assertThat(scene.count("trip where id = ?", expired)).isZero();
    }
  }

  /** 행을 쥔 채 요청들을 차례로 잠금 앞에 세운 뒤 놓는다. */
  private List<MockHttpServletResponse> inOrder(
      String lock, List<Callable<MockHttpServletResponse>> requests) throws Exception {
    ExecutorService pool = Executors.newFixedThreadPool(requests.size());
    try (Connection blocker = dataSource.getConnection()) {
      blocker.setAutoCommit(false);
      try {
        LockWaits.run(blocker, lock);
        List<Future<MockHttpServletResponse>> pending = new ArrayList<>();
        for (Callable<MockHttpServletResponse> request : requests) {
          pending.add(pool.submit(request));
          LockWaits.await(jdbc, pending.size());
        }
        blocker.rollback();
        List<MockHttpServletResponse> responses = new ArrayList<>();
        for (Future<MockHttpServletResponse> response : pending) {
          responses.add(response.get(20, TimeUnit.SECONDS));
        }
        return responses;
      } finally {
        blocker.rollback();
      }
    } finally {
      pool.shutdownNow();
    }
  }

  @SafeVarargs
  private static List<Integer> atOnce(Callable<MockHttpServletResponse>... requests)
      throws Exception {
    List<Callable<Integer>> statuses = new ArrayList<>();
    for (Callable<MockHttpServletResponse> request : requests) {
      statuses.add(() -> request.call().getStatus());
    }
    return Concurrent.atOnce(statuses);
  }

  private MockHttpServletResponse changeQuantity(Person who, long trip, long item)
      throws Exception {
    return scene.send(
        who,
        patch("/trips/{t}/items/{i}", publicId(trip), item),
        "{\"quantity\":3,\"version\":" + scene.version(item) + "}");
  }

  private MockHttpServletResponse assign(Person who, long trip, long item, long assignee)
      throws Exception {
    return scene.send(
        who,
        post("/trips/{t}/items/{i}/assignee", publicId(trip), item),
        "{\"assigneeMemberId\":%d,\"version\":%d}".formatted(assignee, scene.version(item)));
  }

  private MockHttpServletResponse editExpense(Person who, long trip, long expense, String field)
      throws Exception {
    return scene.send(
        who,
        patch("/trips/{t}/expenses/{e}", publicId(trip), expense),
        "{\"version\":0," + field + "}");
  }

  private long required(Person who, long trip) throws Exception {
    return id(scene.addItem(who, trip, "{\"category\":\"REQUIRED\",\"name\":\"여권\"}"), "$.id");
  }

  private long accounts(Person... people) {
    long found = 0;
    for (Person person : people) {
      found += scene.count("app_user where id = ?", person.userId());
    }
    return found;
  }

  private static void expectNotFound(MockHttpServletResponse response) throws Exception {
    expectNotFound(response, "TRIP_NOT_FOUND");
  }

  private static void expectNotFound(MockHttpServletResponse response, String code)
      throws Exception {
    String body = response.getContentAsString(StandardCharsets.UTF_8);
    assertThat(response.getStatus()).as(body).isEqualTo(404);
    assertThat((String) JsonPath.read(body, "$.code")).isEqualTo(code);
  }
}
