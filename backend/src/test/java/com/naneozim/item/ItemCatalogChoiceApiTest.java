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
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.Cookie;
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

// 이름 확인에서 고른 품목의 저장 (AI·N N05, log 12/22, openapi
// CreateItemRequest·UpdateItemRequest.catalogItemId)
@IntegrationTest
class ItemCatalogChoiceApiTest {

  static final String CHOSEN = "naneozim.ai.catalog.chosen";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired MeterRegistry meters;
  @Autowired TransactionTemplate tx;

  long trip;
  long haram;
  long minji;
  long kakaoHaram;
  long kakaoMinji;
  long powerBank;

  @BeforeEach
  void setUp() {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    kakaoHaram = 70_000 + trip * 10 + 1;
    kakaoMinji = kakaoHaram + 1;
    haram = fixtures.member(trip, fixtures.user(kakaoHaram), "하람", null);
    minji = fixtures.member(trip, fixtures.user(kakaoMinji), "민지", null);
    powerBank = catalogId("보조배터리");
  }

  @Test
  void 고른_품목으로_추가하면_이름은_그대로고_품목과_예상_무게는_고른_품목을_따른다() throws Exception {
    double before = chosen("create");

    create(
            kakaoHaram,
            "{\"category\":\"PERSONAL\",\"name\":\"배터리\",\"catalogItemId\":" + powerBank + "}")
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.name").value("배터리"))
        .andExpect(jsonPath("$.weightG").value(200))
        .andExpect(jsonPath("$.weightEstimated").value(true))
        // 고른 품목이 위험 품목이라 위치를 비워 두고 직접 고르게 한다(S10)
        .andExpect(jsonPath("$.location").isEmpty());

    assertThat(
            jdbc.queryForObject(
                "select catalog_item_id from item where trip_id = ? and name = '배터리'",
                Long.class,
                trip))
        .isEqualTo(powerBank);
    assertThat(chosen("create")).isEqualTo(before + 1);
  }

  @Test
  void 고른_품목을_보내지_않으면_이름으로_찾고_선택으로_세지_않는다() throws Exception {
    double before = chosen("create");

    long id = createdId(kakaoHaram, "{\"category\":\"PERSONAL\",\"name\":\"배터리\"}");

    assertThat(itemRow(id)).isEqualTo("배터리 null");
    assertThat(chosen("create")).isEqualTo(before);
  }

  @Test
  void 품목_사전에_없는_catalogItemId로_추가하면_400이고_세지_않는다() throws Exception {
    double before = chosen("create");

    create(kakaoHaram, "{\"category\":\"PERSONAL\",\"name\":\"배터리\",\"catalogItemId\":987654321}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));

    assertThat(
            jdbc.queryForObject("select count(*) from item where trip_id = ?", Integer.class, trip))
        .isZero();
    assertThat(chosen("create")).isEqualTo(before);
  }

  @Test
  void 품목_사전에_없는_catalogItemId로_고치면_400이고_세지_않는다() throws Exception {
    long id = createdId(kakaoHaram, "{\"category\":\"PERSONAL\",\"name\":\"배터리\"}");
    double before = chosen("update");

    update(kakaoHaram, id, "{\"version\":0,\"catalogItemId\":987654321}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));

    assertThat(itemRow(id)).isEqualTo("배터리 null");
    assertThat(chosen("update")).isEqualTo(before);
  }

  @Test
  void 이름은_그대로_두고_고른_품목만_보내면_품목과_직접_넣지_않은_무게가_바뀌고_version이_오른다() throws Exception {
    long id = createdId(kakaoHaram, "{\"category\":\"PERSONAL\",\"name\":\"배터리\"}");
    long byHand =
        createdId(kakaoHaram, "{\"category\":\"PERSONAL\",\"name\":\"충전 배터리\",\"weightG\":90}");
    double before = chosen("update");

    update(kakaoHaram, id, "{\"version\":0,\"catalogItemId\":" + powerBank + "}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("배터리"))
        .andExpect(jsonPath("$.weightG").value(200))
        .andExpect(jsonPath("$.weightEstimated").value(true))
        .andExpect(jsonPath("$.version").value(1));
    update(kakaoHaram, byHand, "{\"version\":0,\"catalogItemId\":" + powerBank + "}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.weightG").value(90))
        .andExpect(jsonPath("$.weightEstimated").value(false));

    assertThat(itemRow(id)).isEqualTo("배터리 " + powerBank);
    assertThat(itemRow(byHand)).isEqualTo("충전 배터리 " + powerBank);
    assertThat(chosen("update")).isEqualTo(before + 2);
  }

  @Test
  void 고른_품목은_다른_필드를_고쳐도_남고_이름을_고치면_이름으로_다시_찾는다() throws Exception {
    long id =
        createdId(
            kakaoHaram,
            "{\"category\":\"PERSONAL\",\"name\":\"배터리\",\"catalogItemId\":" + powerBank + "}");

    update(kakaoHaram, id, "{\"version\":0,\"quantity\":2}").andExpect(status().isOk());
    assertThat(itemRow(id)).isEqualTo("배터리 " + powerBank);

    update(kakaoHaram, id, "{\"version\":1,\"name\":\"카메라\"}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.weightG").value(500));
    assertThat(itemRow(id)).isEqualTo("카메라 " + catalogId("카메라"));
  }

  @Test
  void 고른_품목을_null로_보내면_이름으로_다시_찾고_옛_품목의_예상_무게와_조건을_비운다() throws Exception {
    long id =
        createdId(
            kakaoHaram,
            "{\"category\":\"PERSONAL\",\"name\":\"배터리\",\"conditions\":{\"batteryWh\":37},"
                + "\"catalogItemId\":"
                + powerBank
                + "}");
    long byHand =
        createdId(
            kakaoHaram,
            "{\"category\":\"PERSONAL\",\"name\":\"충전 배터리\",\"weightG\":90,\"catalogItemId\":"
                + powerBank
                + "}");
    double before = chosen("update");

    update(kakaoHaram, id, "{\"version\":0,\"catalogItemId\":null}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("배터리"))
        .andExpect(jsonPath("$.catalogItem").isEmpty())
        .andExpect(jsonPath("$.weightG").isEmpty())
        .andExpect(jsonPath("$.conditions").isEmpty())
        .andExpect(jsonPath("$.version").value(1));
    update(kakaoHaram, byHand, "{\"version\":0,\"catalogItemId\":null}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.weightG").value(90))
        .andExpect(jsonPath("$.weightEstimated").value(false));

    assertThat(itemRow(id)).isEqualTo("배터리 null");
    assertThat(itemRow(byHand)).isEqualTo("충전 배터리 null");
    assertThat(chosen("update")).isEqualTo(before);
  }

  @Test
  void 이름만으로_찾는_품목은_null을_보내도_그대로다() throws Exception {
    long id = createdId(kakaoHaram, "{\"category\":\"PERSONAL\",\"name\":\"카메라\"}");
    long camera = catalogId("카메라");

    update(kakaoHaram, id, "{\"version\":0,\"catalogItemId\":null}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.weightG").value(500))
        .andExpect(jsonPath("$.version").value(0));
    assertThat(itemRow(id)).isEqualTo("카메라 " + camera);

    // 다른 품목을 골라 둔 짐은 이름으로 찾은 품목으로 돌아간다
    update(kakaoHaram, id, "{\"version\":0,\"catalogItemId\":" + powerBank + "}")
        .andExpect(status().isOk());
    update(kakaoHaram, id, "{\"version\":1,\"catalogItemId\":null}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.weightG").value(500));
    assertThat(itemRow(id)).isEqualTo("카메라 " + camera);
  }

  @Test
  void 필수_짐에_null을_보내면_모든_멤버의_예상_무게와_조건을_비우고_직접_넣은_무게는_둔다() throws Exception {
    long id =
        createdId(
            kakaoMinji,
            "{\"category\":\"REQUIRED\",\"name\":\"배터리\",\"catalogItemId\":" + powerBank + "}");

    update(kakaoHaram, id, "{\"version\":0,\"weightG\":90,\"conditions\":{\"batteryWh\":37}}")
        .andExpect(status().isOk());
    long version = jdbc.queryForObject("select version from item where id = ?", Long.class, id);

    update(kakaoMinji, id, "{\"version\":" + version + ",\"catalogItemId\":null}")
        .andExpect(status().isOk());

    assertThat(itemRow(id)).isEqualTo("배터리 null");
    assertThat(
            jdbc.queryForList(
                "select concat_ws(' ', member_id, coalesce(weight_g::text, '-'), conditions is null)"
                    + " from required_item_state where item_id = ? order by member_id",
                String.class,
                id))
        .containsExactly(haram + " 90 t", minji + " - t");
  }

  @Test
  void 필수_짐에_고른_품목을_보내면_모든_멤버_값의_직접_넣지_않은_무게가_바뀐다() throws Exception {
    long id = createdId(kakaoMinji, "{\"category\":\"REQUIRED\",\"name\":\"배터리\"}");

    update(kakaoMinji, id, "{\"version\":0,\"catalogItemId\":" + powerBank + "}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.weightG").value(200));

    assertThat(itemRow(id)).isEqualTo("배터리 " + powerBank);
    assertThat(
            jdbc.queryForList(
                "select concat_ws(' ', member_id, weight_g, weight_estimated)"
                    + " from required_item_state where item_id = ? order by member_id",
                String.class,
                id))
        .containsExactly(haram + " 200 t", minji + " 200 t");
  }

  @Test
  void 지금과_같은_품목을_다시_보내면_짐은_그대로고_선택으로_세지_않는다() throws Exception {
    long id =
        createdId(
            kakaoHaram,
            "{\"category\":\"PERSONAL\",\"name\":\"배터리\",\"catalogItemId\":" + powerBank + "}");
    double before = chosen("update");

    update(kakaoHaram, id, "{\"version\":0,\"quantity\":2,\"catalogItemId\":" + powerBank + "}")
        .andExpect(status().isOk());

    assertThat(itemRow(id)).isEqualTo("배터리 " + powerBank);
    assertThat(chosen("update")).isEqualTo(before);
  }

  @Test
  void 옛_version으로_고른_품목을_보내면_409와_latest이고_품목도_바뀌지_않고_세지_않는다() throws Exception {
    long id = createdId(kakaoHaram, "{\"category\":\"PERSONAL\",\"name\":\"배터리\"}");
    update(kakaoHaram, id, "{\"version\":0,\"quantity\":2}").andExpect(status().isOk());
    double before = chosen("update");

    update(kakaoHaram, id, "{\"version\":0,\"catalogItemId\":" + powerBank + "}")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("ITEM_VERSION_CONFLICT"))
        .andExpect(jsonPath("$.latest.version").value(1));

    assertThat(itemRow(id)).isEqualTo("배터리 null");
    assertThat(chosen("update")).isEqualTo(before);

    update(kakaoHaram, id, "{\"version\":1,\"catalogItemId\":" + powerBank + "}")
        .andExpect(status().isOk());
    update(kakaoHaram, id, "{\"version\":1,\"catalogItemId\":null}")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.latest.version").value(2));
    assertThat(itemRow(id)).isEqualTo("배터리 " + powerBank);
  }

  @Test
  @DisplayName("NT16 남의 개인 짐에 고른 품목을 보내면 품목 번호가 맞든 틀리든 없는 짐과 같은 404다")
  void 남의_개인_짐에_고른_품목을_보내면_404() throws Exception {
    long minjis = createdId(kakaoMinji, "{\"category\":\"PERSONAL\",\"name\":\"배터리\"}");

    for (String catalogItemId : List.of(String.valueOf(powerBank), "987654321", "null")) {
      for (long id : List.of(minjis, 987_654_321L)) {
        update(kakaoHaram, id, "{\"version\":0,\"catalogItemId\":" + catalogItemId + "}")
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("ITEM_NOT_FOUND"));
      }
    }
    assertThat(itemRow(minjis)).isEqualTo("배터리 null");
  }

  @Test
  void 필수_짐의_품목을_고를_때는_trip_행을_잠가_참여가_끝난_뒤_그_멤버의_값도_고른_품목을_따른다() throws Exception {
    long id = createdId(kakaoMinji, "{\"category\":\"REQUIRED\",\"name\":\"배터리\"}");
    Cookie minjiLogin = Sessions.login(mvc, kakaoMinji);
    TripFixtures fixtures = new TripFixtures(jdbc);
    long junhoUser = fixtures.user(kakaoHaram + 2);
    long[] junho = new long[1];
    CountDownLatch locked = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      // 준호가 참여하는 중이다: trip 행을 잠그고 멤버와 필수 짐 값(옛 품목의 무게 없음)을 만들었지만 아직 커밋하지 않았다
      Future<?> join =
          pool.submit(
              () ->
                  tx.executeWithoutResult(
                      s -> {
                        jdbc.queryForObject(
                            "select id from trip where id = ? for update", Long.class, trip);
                        junho[0] = fixtures.member(trip, junhoUser, "준호", null);
                        jdbc.update(
                            "insert into required_item_state (item_id, member_id, trip_id, quantity,"
                                + " weight_g, weight_estimated, updated_at)"
                                + " values (?, ?, ?, 1, null, false, now())",
                            id,
                            junho[0],
                            trip);
                        locked.countDown();
                        await(release);
                      }));
      locked.await();
      Future<Integer> choose =
          pool.submit(
              () ->
                  mvc.perform(
                          patch("/trips/{t}/items/{id}", publicId(trip), id)
                              .cookie(minjiLogin)
                              .with(csrf())
                              .contentType(MediaType.APPLICATION_JSON)
                              .content("{\"version\":0,\"catalogItemId\":" + powerBank + "}"))
                      .andReturn()
                      .getResponse()
                      .getStatus());

      Thread.sleep(500);
      assertThat(choose.isDone()).as("참여의 잠금이 풀리기 전에는 바꾸지 않는다").isFalse();
      release.countDown();
      join.get(10, TimeUnit.SECONDS);
      assertThat(choose.get(10, TimeUnit.SECONDS)).isEqualTo(200);
      assertThat(
              jdbc.queryForObject(
                  "select weight_g from required_item_state where item_id = ? and member_id = ?",
                  Integer.class,
                  id,
                  junho[0]))
          .isEqualTo(200);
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

  private long catalogId(String name) {
    return jdbc.queryForObject("select id from catalog_item where name = ?", Long.class, name);
  }

  private String itemRow(long id) {
    return jdbc.queryForObject(
        "select concat(name, ' ', coalesce(catalog_item_id::text, 'null')) from item where id = ?",
        String.class,
        id);
  }

  private double chosen(String action) {
    return meters.counter(CHOSEN, "action", action).count();
  }

  private ResultActions create(long kakaoUserId, String body) throws Exception {
    return mvc.perform(
        post("/trips/{t}/items", publicId(trip))
            .cookie(Sessions.login(mvc, kakaoUserId))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private long createdId(long kakaoUserId, String body) throws Exception {
    String json =
        create(kakaoUserId, body)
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
}
