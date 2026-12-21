package com.naneozim.expense;

import static com.naneozim.expense.ExpenseCreateApiTest.body;
import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.Concurrent;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.List;
import java.util.UUID;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 지출 등록·수정과 방 나가기가 겹칠 때(S22, #281, #285, NT95, NT96, NT97). 지출 쪽이 멤버를 '나가지 않음'으로 본 뒤 나가기가 먼저 커밋되면
 * 나간 멤버가 지출에 새로 들어간다. 지출 쪽이 넣을 멤버 행을 잠가 나가기가 지출 커밋을 기다리게 한다.
 *
 * <p>순서를 정해 재현하려고 테스트가 따로 연 연결로 지출 쪽이 멤버를 본 다음 단계(지출 INSERT, 나눌 사람 DELETE)를 막아 둔다. 이 경쟁을 잡는 것은 이 두
 * 테스트다. 20회 동시 요청 테스트는 잠금을 더해도 교착·500이 없는지만 본다(경쟁에서 진 쪽의 결과는 고치기 전에도 같다).
 */
@IntegrationTest
class ExpenseLeaveRaceApiTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired DataSource dataSource;

  long trip;
  long haram;
  long minji;
  long junho;
  Cookie haramLogin;
  Cookie junhoLogin;

  @BeforeEach
  void setUp() throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    long kakaoHaram = 81_000 + trip * 10 + 1;
    haram = fixtures.member(trip, fixtures.user(kakaoHaram), "하람", null);
    minji = fixtures.member(trip, fixtures.user(kakaoHaram + 1), "민지", null);
    junho = fixtures.member(trip, fixtures.user(kakaoHaram + 2), "준호", null);
    jdbc.update("update trip set host_member_id = ? where id = ?", haram, trip);
    haramLogin = Sessions.login(mvc, kakaoHaram);
    junhoLogin = Sessions.login(mvc, kakaoHaram + 2);
  }

  @Test
  @DisplayName("NT95 나간 멤버를 새로 넣는 지출 수정이 진행 중이면 그 멤버의 나가기는 수정이 끝날 때까지 기다린다")
  void 지출_수정_중에는_새로_넣는_멤버의_나가기가_기다린다() throws Exception {
    long id = create(body("저녁", 30_000, haram, haram, minji));
    try (Connection blocker = dataSource.getConnection()) {
      blocker.setAutoCommit(false);
      // 수정이 멤버를 본 뒤 나눌 사람을 지우는 단계에서 멈추게 한다
      run(blocker, "select 1 from expense_share where expense_id = " + id + " for update");

      ExecutorService pool = Executors.newFixedThreadPool(2);
      try {
        Future<Integer> edit =
            pool.submit(
                () ->
                    status(
                        patch("/trips/{t}/expenses/{id}", publicId(trip), id)
                            .cookie(haramLogin)
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(
                                "{\"version\":0,\"shareMemberIds\":[%d,%d,%d]}"
                                    .formatted(haram, minji, junho))));
        awaitWaiting(1);
        Future<Integer> leave = pool.submit(this::leaveJunho);

        assertThat(waitingWithin(2, leave)).as("나가기가 진행 중인 지출 수정을 기다린다").isTrue();
        blocker.rollback();
        assertThat(edit.get(20, TimeUnit.SECONDS)).isEqualTo(200);
        assertThat(leave.get(20, TimeUnit.SECONDS)).isEqualTo(204);
      } finally {
        pool.shutdownNow();
      }
    }
  }

  @Test
  @DisplayName("NT96 나간 멤버를 넣는 지출 등록이 진행 중이면 그 멤버의 나가기는 등록이 끝날 때까지 기다린다")
  void 지출_등록_중에는_넣는_멤버의_나가기가_기다린다() throws Exception {
    UUID key = UUID.randomUUID();
    try (Connection blocker = dataSource.getConnection()) {
      blocker.setAutoCommit(false);
      // 같은 멱등키를 커밋하지 않고 넣어 두면 등록이 멤버를 본 뒤 INSERT에서 멈춘다
      run(
          blocker,
          ("insert into expense (trip_id, title, amount_won, payer_member_id,"
                  + " registered_by_member_id, idempotency_key, version, created_at, updated_at)"
                  + " values (%d, '막기', 1, %d, %d, '%s', 0, now(), now())")
              .formatted(trip, haram, haram, key));

      ExecutorService pool = Executors.newFixedThreadPool(2);
      try {
        Future<Integer> created =
            pool.submit(
                () ->
                    status(
                        post("/trips/{t}/expenses", publicId(trip))
                            .cookie(haramLogin)
                            .with(csrf())
                            .header("Idempotency-Key", key.toString())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body("택시", 30_000, junho, haram, junho))));
        awaitWaiting(1);
        Future<Integer> leave = pool.submit(this::leaveJunho);

        assertThat(waitingWithin(2, leave)).as("나가기가 진행 중인 지출 등록을 기다린다").isTrue();
        blocker.rollback();
        assertThat(created.get(20, TimeUnit.SECONDS)).isEqualTo(201);
        assertThat(leave.get(20, TimeUnit.SECONDS)).isEqualTo(204);
      } finally {
        pool.shutdownNow();
      }
    }
  }

  @Test
  @DisplayName("NT97 같은 멱등키 등록이 커밋되기 전에 다시 보낸 요청은 그 사이 결제자가 나가도 처음 지출을 200으로 받는다")
  void 같은_키_재시도가_나가기와_겹쳐도_처음_지출이다() throws Exception {
    UUID key = UUID.randomUUID();
    long first;
    try (Connection blocker = dataSource.getConnection()) {
      blocker.setAutoCommit(false);
      // 처음 요청 A: 준호를 결제자로 같은 키 지출을 넣고 아직 커밋하지 않았다
      try (PreparedStatement insert =
          blocker.prepareStatement(
              ("insert into expense (trip_id, title, amount_won, payer_member_id,"
                      + " registered_by_member_id, idempotency_key, version, created_at,"
                      + " updated_at) values (%d, '택시', 30000, %d, %d, '%s', 0, now(), now())"
                      + " returning id")
                  .formatted(trip, junho, haram, key))) {
        try (var rs = insert.executeQuery()) {
          rs.next();
          first = rs.getLong(1);
        }
      }
      // 재시도 B가 키를 본 다음 멤버를 잠그기 전에 멈추고, 나가기가 B보다 먼저 줄을 서게 한다
      run(blocker, "select 1 from member where id = " + junho + " for update");

      ExecutorService pool = Executors.newFixedThreadPool(2);
      try {
        Future<Integer> leave = pool.submit(this::leaveJunho);
        awaitWaiting(1);
        Future<String> retry =
            pool.submit(
                () -> {
                  var response =
                      mvc.perform(
                              post("/trips/{t}/expenses", publicId(trip))
                                  .cookie(haramLogin)
                                  .with(csrf())
                                  .header("Idempotency-Key", key.toString())
                                  .contentType(MediaType.APPLICATION_JSON)
                                  .content(body("택시", 30_000, junho, haram, junho)))
                          .andReturn()
                          .getResponse();
                  return response.getStatus() + " " + response.getContentAsString();
                });
        awaitWaiting(2);
        blocker.commit();

        assertThat(leave.get(20, TimeUnit.SECONDS)).isEqualTo(204);
        String answer = retry.get(20, TimeUnit.SECONDS);
        assertThat(answer).startsWith("200 ");
        assertThat(((Number) JsonPath.read(answer.substring(4), "$.id")).longValue())
            .isEqualTo(first);
      } finally {
        pool.shutdownNow();
      }
    }
  }

  @Test
  @DisplayName("NT95 나가기와 그 멤버를 새로 넣는 지출 수정을 20회 동시에 보내도 교착·500이 없다")
  void 나가기와_지출_수정을_동시에_보내도_교착이_없다() throws Exception {
    for (int round = 0; round < 20; round++) {
      setUp();
      long id = create(body("저녁", 30_000, haram, haram, minji));
      List<Integer> statuses =
          Concurrent.atOnce(
              List.<Callable<Integer>>of(
                  () ->
                      status(
                          patch("/trips/{t}/expenses/{id}", publicId(trip), id)
                              .cookie(haramLogin)
                              .with(csrf())
                              .contentType(MediaType.APPLICATION_JSON)
                              .content(
                                  "{\"version\":0,\"shareMemberIds\":[%d,%d,%d]}"
                                      .formatted(haram, minji, junho))),
                  this::leaveJunho));
      assertThat(statuses.get(1)).isEqualTo(204);
      assertThat(statuses.get(0)).isIn(200, 400);
      if (statuses.get(0) == 400) {
        assertThat(shares(id)).doesNotContain(junho);
      }
    }
  }

  @Test
  @DisplayName("NT96 나가기와 그 멤버를 넣는 지출 등록을 20회 동시에 보내도 교착·500이 없다")
  void 나가기와_지출_등록을_동시에_보내도_교착이_없다() throws Exception {
    for (int round = 0; round < 20; round++) {
      setUp();
      List<Integer> statuses =
          Concurrent.atOnce(
              List.<Callable<Integer>>of(
                  () ->
                      status(
                          post("/trips/{t}/expenses", publicId(trip))
                              .cookie(haramLogin)
                              .with(csrf())
                              .header("Idempotency-Key", UUID.randomUUID().toString())
                              .contentType(MediaType.APPLICATION_JSON)
                              .content(body("택시", 30_000, junho, haram, junho))),
                  this::leaveJunho));
      assertThat(statuses.get(1)).isEqualTo(204);
      assertThat(statuses.get(0)).isIn(201, 400);
      if (statuses.get(0) == 400) {
        assertThat(
                jdbc.queryForObject(
                    "select count(*) from expense where trip_id = ?", Long.class, trip))
            .isZero();
      }
    }
  }

  private int leaveJunho() throws Exception {
    return status(
        post("/trips/{t}/me/leave", publicId(trip))
            .cookie(junhoLogin)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"nextHostMemberId\":null}"));
  }

  private int status(
      org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request)
      throws Exception {
    return mvc.perform(request).andReturn().getResponse().getStatus();
  }

  private long create(String body) throws Exception {
    String json =
        mvc.perform(
                post("/trips/{t}/expenses", publicId(trip))
                    .cookie(haramLogin)
                    .with(csrf())
                    .header("Idempotency-Key", UUID.randomUUID().toString())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
            .andReturn()
            .getResponse()
            .getContentAsString();
    return ((Number) JsonPath.read(json, "$.id")).longValue();
  }

  private List<Long> shares(long expenseId) {
    return jdbc.queryForList(
        "select member_id from expense_share where expense_id = ?", Long.class, expenseId);
  }

  private static void run(Connection connection, String sql) throws Exception {
    try (PreparedStatement statement = connection.prepareStatement(sql)) {
      statement.execute();
    }
  }

  /** 잠금을 기다리는 연결이 count개가 될 때까지 기다린다(최대 10초). */
  private void awaitWaiting(int count) throws InterruptedException {
    for (int i = 0; i < 200; i++) {
      if (waiting() >= count) {
        return;
      }
      Thread.sleep(50);
    }
    throw new AssertionError("요청이 잠금을 기다리지 않는다");
  }

  /** seconds초 안에 끝나지 않고 잠금을 기다리면 true. 그 안에 끝나면 false. */
  private boolean waitingWithin(int seconds, Future<Integer> request) throws InterruptedException {
    for (int i = 0; i < seconds * 20; i++) {
      if (request.isDone()) {
        return false;
      }
      if (waiting() >= 2) {
        return true;
      }
      Thread.sleep(50);
    }
    return !request.isDone();
  }

  private long waiting() {
    return jdbc.queryForObject(
        "select count(*) from pg_stat_activity"
            + " where datname = current_database() and wait_event_type = 'Lock'"
            // 이 테스트의 지출·나가기 요청만 센다(다른 테스트가 함께 돌아도 판정이 흔들리지 않게)
            + " and (query like '%expense%' or query like '%member%')",
        Long.class);
  }
}
