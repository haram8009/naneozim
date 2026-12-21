package com.naneozim.item;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

// 짐 수정 (api.md 짐, S5, NT15, NT16, NT19). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class ItemUpdateApiTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TransactionTemplate tx;

  long trip;
  long haram;
  long minji;
  long kakaoHaram;
  long kakaoMinji;

  @BeforeEach
  void setUp() {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    kakaoHaram = 50_000 + trip * 10 + 1;
    kakaoMinji = kakaoHaram + 1;
    haram = fixtures.member(trip, fixtures.user(kakaoHaram), "하람", null);
    minji = fixtures.member(trip, fixtures.user(kakaoMinji), "민지", null);
  }

  @Test
  void 이름을_바꾸면_직접_넣지_않은_무게만_새_품목을_따르고_version이_오른다() throws Exception {
    long id = create(kakaoHaram, "{\"category\":\"PERSONAL\",\"name\":\"보조배터리\"}");

    update(kakaoHaram, id, "{\"version\":0,\"name\":\" 카메라 \",\"quantity\":2,\"visible\":true}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("카메라"))
        .andExpect(jsonPath("$.weightG").value(500))
        .andExpect(jsonPath("$.weightEstimated").value(true))
        .andExpect(jsonPath("$.quantity").value(2))
        .andExpect(jsonPath("$.visible").value(true))
        .andExpect(jsonPath("$.version").value(1));
    update(kakaoHaram, id, "{\"version\":1,\"name\":\"가족사진\"}")
        .andExpect(jsonPath("$.weightG").isEmpty())
        .andExpect(jsonPath("$.weightEstimated").value(false));
    long byHand = create(kakaoHaram, "{\"category\":\"PERSONAL\",\"name\":\"부적\",\"weightG\":7}");
    update(kakaoHaram, byHand, "{\"version\":0,\"name\":\"카메라\"}")
        .andExpect(jsonPath("$.weightG").value(7))
        .andExpect(jsonPath("$.weightEstimated").value(false));
  }

  @Test
  void 오래된_version이면_409와_부른_사람_기준의_최신_짐이다() throws Exception {
    long id = create(kakaoMinji, "{\"category\":\"SHARED\",\"name\":\"멀티탭\"}");
    update(kakaoMinji, id, "{\"version\":0,\"quantity\":2}").andExpect(status().isOk());

    update(kakaoHaram, id, "{\"version\":0,\"name\":\"우산\"}")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("ITEM_VERSION_CONFLICT"))
        .andExpect(jsonPath("$.message").value("다른 멤버가 먼저 바꿨어요."))
        .andExpect(jsonPath("$.latest.name").value("멀티탭"))
        .andExpect(jsonPath("$.latest.quantity").value(2))
        .andExpect(jsonPath("$.latest.version").value(1));
  }

  @Test
  @DisplayName("NT16 준호가 민지의 공개한 개인 짐을 고치면 version이 틀려도 없는 ID와 같은 404다")
  void 남의_개인_짐_수정은_404() throws Exception {
    long minjis =
        create(kakaoMinji, "{\"category\":\"PERSONAL\",\"name\":\"일기장\",\"visible\":true}");

    assertThat(notFound(minjis)).isEqualTo(notFound(987_654_321L)).contains("ITEM_NOT_FOUND");
    assertThat(jdbc.queryForObject("select name from item where id = ?", String.class, minjis))
        .isEqualTo("일기장");
  }

  @Test
  @DisplayName("NT15·NT19 공용 짐의 분류를 바꾸거나 비공개로 하거나 다른 짐에 구매를 넣으면 400이다")
  void 공용_짐_규칙() throws Exception {
    long shared = create(kakaoMinji, "{\"category\":\"SHARED\",\"name\":\"멀티탭\"}");
    long personal = create(kakaoHaram, "{\"category\":\"PERSONAL\",\"name\":\"양말\"}");
    long required = create(kakaoHaram, "{\"category\":\"REQUIRED\",\"name\":\"여권\"}");

    expect400(shared, "{\"version\":0,\"category\":\"PERSONAL\"}", "공용 짐은 분류를 바꿀 수 없어요.");
    expect400(personal, "{\"version\":0,\"category\":\"SHARED\"}", "공용 짐은 분류를 바꿀 수 없어요.");
    expect400(shared, "{\"version\":0,\"visible\":false}", "공용 짐은 늘 공개돼요.");
    expect400(personal, "{\"version\":0,\"needsPurchase\":true}", "공용 짐에서만 할 수 있어요.");
    expect400(shared, "{\"version\":0,\"location\":\"ON_BODY\"}", "입력한 내용을 다시 확인해 주세요.");
    expect400(personal, "{\"version\":0,\"name\":\"  \"}", "입력한 내용을 다시 확인해 주세요.");
    expect400(required, "{\"version\":0,\"visible\":true}", "입력한 내용을 다시 확인해 주세요.");
    expect400(personal, "{\"name\":\"양말\"}", "입력한 내용을 다시 확인해 주세요.");
    expect400(personal, "{\"version\":0,\"quantity\":0}", "입력한 내용을 다시 확인해 주세요.");
  }

  @Test
  @DisplayName("NT15 필수 짐의 내 값을 바꾸면 내 값만 바뀌고 version은 그대로다")
  void 필수_짐_내_값() throws Exception {
    long id = create(kakaoMinji, "{\"category\":\"REQUIRED\",\"name\":\"여권\"}");

    update(kakaoHaram, id, "{\"version\":0,\"quantity\":2,\"weightG\":30,\"location\":\"ON_BODY\"}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.quantity").value(2))
        .andExpect(jsonPath("$.weightG").value(30))
        .andExpect(jsonPath("$.weightEstimated").value(false))
        .andExpect(jsonPath("$.location").value("ON_BODY"))
        .andExpect(jsonPath("$.version").value(0));

    assertThat(states(id)).containsExactly(haram + " 2 30 f ON_BODY", minji + " 1 50 t CHECKED");
  }

  @Test
  void 필수_짐의_409_latest는_부른_사람의_값이다() throws Exception {
    long id = create(kakaoMinji, "{\"category\":\"REQUIRED\",\"name\":\"여권\",\"quantity\":3}");
    update(kakaoMinji, id, "{\"version\":0,\"name\":\"신분증\"}").andExpect(status().isOk());

    update(kakaoHaram, id, "{\"version\":0,\"quantity\":2}")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.latest.name").value("신분증"))
        .andExpect(jsonPath("$.latest.quantity").value(1))
        .andExpect(jsonPath("$.latest.weightG").value(20));
  }

  @Test
  void 다른_방의_짐은_고칠_수_없다() throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    long otherTrip = fixtures.trip();
    long kakaoOther = 50_000 + trip * 10 + 8;
    fixtures.member(otherTrip, fixtures.user(kakaoOther), "준호", null);
    long others =
        jdbc.queryForObject(
            """
            insert into item (trip_id, category, name, quantity, weight_estimated, checked,
                              needs_purchase, version, created_at, updated_at)
            values (?, 'SHARED', '텐트', 1, false, false, false, 0, now(), now()) returning id
            """,
            Long.class,
            otherTrip);

    update(kakaoHaram, others, "{\"version\":0,\"name\":\"내꺼\"}")
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("ITEM_NOT_FOUND"));
    assertThat(jdbc.queryForObject("select name from item where id = ?", String.class, others))
        .isEqualTo("텐트");
  }

  @Test
  @DisplayName("NT15 민지가 필수 짐 이름을 바꾸면 모두에게 바뀌고 예상 무게만 새 품목을 따른다")
  void 필수_짐_이름() throws Exception {
    long id = create(kakaoMinji, "{\"category\":\"REQUIRED\",\"name\":\"여권\"}");
    update(kakaoHaram, id, "{\"version\":0,\"weightG\":45}").andExpect(status().isOk());

    update(kakaoMinji, id, "{\"version\":0,\"name\":\"신분증\"}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("신분증"))
        .andExpect(jsonPath("$.weightG").value(20))
        .andExpect(jsonPath("$.version").value(1));

    assertThat(states(id)).containsExactly(haram + " 1 45 f CHECKED", minji + " 1 20 t CHECKED");
  }

  @Test
  @DisplayName("NT15 개인 짐을 필수 짐으로 바꾸면 내 값은 그대로 옮기고 다른 멤버에게 기본값이 생긴다")
  void 개인에서_필수로() throws Exception {
    long id =
        create(kakaoHaram, "{\"category\":\"PERSONAL\",\"name\":\"여권\",\"location\":\"ON_BODY\"}");

    update(kakaoHaram, id, "{\"version\":0,\"category\":\"REQUIRED\",\"quantity\":2}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.category").value("REQUIRED"))
        .andExpect(jsonPath("$.quantity").value(2))
        .andExpect(jsonPath("$.location").value("ON_BODY"))
        .andExpect(jsonPath("$.visible").isEmpty())
        .andExpect(jsonPath("$.version").value(1));

    assertThat(states(id)).containsExactly(haram + " 2 50 t ON_BODY", minji + " 1 50 t CHECKED");
    update(kakaoMinji, id, "{\"version\":1,\"quantity\":3}").andExpect(status().isOk());
  }

  @Test
  @DisplayName("NT15 필수 짐을 개인 짐으로 바꾸면 내 값으로 내 비공개 짐이 되고 다른 멤버의 값은 사라진다")
  void 필수에서_개인으로() throws Exception {
    long id = create(kakaoMinji, "{\"category\":\"REQUIRED\",\"name\":\"여권\"}");
    update(kakaoHaram, id, "{\"version\":0,\"quantity\":2}").andExpect(status().isOk());

    update(kakaoHaram, id, "{\"version\":0,\"category\":\"PERSONAL\"}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.category").value("PERSONAL"))
        .andExpect(jsonPath("$.quantity").value(2))
        .andExpect(jsonPath("$.visible").value(false))
        .andExpect(jsonPath("$.version").value(1));

    assertThat(states(id)).isEmpty();
    update(kakaoMinji, id, "{\"version\":1,\"quantity\":3}").andExpect(status().isNotFound());
  }

  @Test
  void 로그인하지_않으면_401_멤버가_아니면_404다() throws Exception {
    long id = create(kakaoHaram, "{\"category\":\"SHARED\",\"name\":\"멀티탭\"}");
    mvc.perform(
            patch("/trips/{t}/items/{id}", publicId(trip), id)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0}"))
        .andExpect(status().isUnauthorized());
    long stranger = 50_000 + trip * 10 + 9;
    new TripFixtures(jdbc).user(stranger);

    update(stranger, id, "{\"version\":0}")
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
  }

  @Test
  void 같은_version으로_동시에_고치면_한_건만_성공하고_나머지는_409다() throws Exception {
    long id = create(kakaoHaram, "{\"category\":\"SHARED\",\"name\":\"멀티탭\"}");
    Cookie[] logins = {Sessions.login(mvc, kakaoHaram), Sessions.login(mvc, kakaoMinji)};
    int requests = 10;
    CountDownLatch start = new CountDownLatch(1);
    ExecutorService pool = Executors.newFixedThreadPool(requests);
    try {
      List<Future<Integer>> results = new ArrayList<>();
      assertThat(jdbc.queryForObject("select quantity from item where id = ?", Integer.class, id))
          .isEqualTo(1);
      for (int i = 0; i < requests; i++) {
        Cookie login = logins[i % 2];
        // 기본 수량 1을 보내면 바뀐 것이 없어 version이 그대로라 다음 요청도 200이 된다. 모두 다른 값으로 바꾼다
        int quantity = i + 2;
        results.add(
            pool.submit(
                () -> {
                  start.await();
                  return mvc.perform(
                          patch("/trips/{t}/items/{id}", publicId(trip), id)
                              .cookie(login)
                              .with(csrf())
                              .contentType(MediaType.APPLICATION_JSON)
                              .content("{\"version\":0,\"quantity\":" + quantity + "}"))
                      .andReturn()
                      .getResponse()
                      .getStatus();
                }));
      }
      start.countDown();
      List<Integer> statuses = new ArrayList<>();
      for (Future<Integer> result : results) {
        statuses.add(result.get(20, TimeUnit.SECONDS));
      }

      assertThat(statuses).filteredOn(code -> code == 200).hasSize(1);
      assertThat(statuses).filteredOn(code -> code == 409).hasSize(requests - 1);
      assertThat(jdbc.queryForObject("select version from item where id = ?", Long.class, id))
          .isEqualTo(1L);
      int winner = statuses.indexOf(200) + 2;
      assertThat(jdbc.queryForObject("select quantity from item where id = ?", Integer.class, id))
          .as("200을 받은 요청의 값만 남는다")
          .isEqualTo(winner);
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void 개인을_필수로_바꿀_때는_trip_행을_잠가_참여가_끝난_뒤_그_멤버의_값도_만든다() throws Exception {
    long id = create(kakaoHaram, "{\"category\":\"PERSONAL\",\"name\":\"여권\"}");
    Cookie haramLogin = Sessions.login(mvc, kakaoHaram);
    TripFixtures fixtures = new TripFixtures(jdbc);
    long kakaoJunho = kakaoHaram + 2;
    long junhoUser = fixtures.user(kakaoJunho);
    long[] junho = new long[1];
    CountDownLatch locked = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      // 준호가 참여하는 중이다: trip 행을 잠그고 멤버 행을 만들었지만 아직 커밋하지 않았다
      Future<?> join =
          pool.submit(
              () ->
                  tx.executeWithoutResult(
                      s -> {
                        jdbc.queryForObject(
                            "select id from trip where id = ? for update", Long.class, trip);
                        junho[0] = fixtures.member(trip, junhoUser, "준호", null);
                        locked.countDown();
                        await(release);
                      }));
      locked.await();
      Future<Integer> change =
          pool.submit(
              () ->
                  mvc.perform(
                          patch("/trips/{t}/items/{id}", publicId(trip), id)
                              .cookie(haramLogin)
                              .with(csrf())
                              .contentType(MediaType.APPLICATION_JSON)
                              .content("{\"version\":0,\"category\":\"REQUIRED\"}"))
                      .andReturn()
                      .getResponse()
                      .getStatus());

      Thread.sleep(500);
      assertThat(change.isDone()).as("참여의 잠금이 풀리기 전에는 바꾸지 않는다").isFalse();
      release.countDown();
      join.get(10, TimeUnit.SECONDS);
      assertThat(change.get(10, TimeUnit.SECONDS)).isEqualTo(200);
      assertThat(states(id)).hasSize(3).anyMatch(row -> row.startsWith(junho[0] + " "));
    } finally {
      release.countDown();
      pool.shutdownNow();
    }
  }

  private static void await(CountDownLatch latch) {
    try {
      latch.await();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  private String notFound(long id) throws Exception {
    return update(kakaoHaram, id, "{\"version\":9,\"name\":\"내꺼\"}")
        .andExpect(status().isNotFound())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  private void expect400(long id, String body, String message) throws Exception {
    update(kakaoHaram, id, body)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.message").value(message));
  }

  private long create(long kakaoUserId, String body) throws Exception {
    String json =
        mvc.perform(
                post("/trips/{t}/items", publicId(trip))
                    .cookie(Sessions.login(mvc, kakaoUserId))
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return Long.parseLong(json.replaceAll("(?s).*\"id\":(\\d+).*", "$1"));
  }

  private ResultActions update(long kakaoUserId, long id, String body) throws Exception {
    return mvc.perform(
        patch("/trips/{t}/items/{id}", publicId(trip), id)
            .cookie(Sessions.login(mvc, kakaoUserId))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private java.util.List<String> states(long id) {
    return jdbc.queryForList(
        """
        select concat_ws(' ', member_id, quantity, weight_g, weight_estimated, location)
        from required_item_state where item_id = ? order by member_id
        """,
        String.class,
        id);
  }
}
