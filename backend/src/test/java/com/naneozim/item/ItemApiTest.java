package com.naneozim.item;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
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

// 짐 추가·삭제 (api.md 짐, S5, NT15, NT16). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class ItemApiTest {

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
    kakaoHaram = 40_000 + trip * 10 + 1;
    kakaoMinji = kakaoHaram + 1;
    haram = fixtures.member(trip, fixtures.user(kakaoHaram), "하람", null);
    minji = fixtures.member(trip, fixtures.user(kakaoMinji), "민지", null);
  }

  @Test
  void 개인_짐을_추가하면_부른_사람의_비공개_짐이고_품목의_예상_무게가_들어간다() throws Exception {
    create(kakaoHaram, "{\"category\":\"PERSONAL\",\"name\":\" 보조 배터리 \"}")
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.category").value("PERSONAL"))
        .andExpect(jsonPath("$.name").value("보조 배터리"))
        .andExpect(jsonPath("$.quantity").value(1))
        .andExpect(jsonPath("$.weightG").value(200))
        .andExpect(jsonPath("$.weightEstimated").value(true))
        // 보조배터리는 위험 품목이라 위치를 비워 두고 직접 고르게 한다(S10)
        .andExpect(jsonPath("$.location").isEmpty())
        .andExpect(jsonPath("$.visible").value(false))
        .andExpect(jsonPath("$.checked").value(false))
        .andExpect(jsonPath("$.needsPurchase").isEmpty());
    assertThat(owner("보조 배터리")).isEqualTo(haram);
  }

  @Test
  @DisplayName("NT15 방장이 아닌 민지가 공용 짐을 추가하면 방에 하나 생긴다")
  void 공용_짐_추가() throws Exception {
    create(
            kakaoMinji,
            "{\"category\":\"SHARED\",\"name\":\"멀티탭\",\"needsPurchase\":true,\"weightG\":0,"
                + "\"assigneeMemberId\":"
                + haram
                + "}")
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.category").value("SHARED"))
        .andExpect(jsonPath("$.weightG").value(0))
        .andExpect(jsonPath("$.weightEstimated").value(false))
        .andExpect(jsonPath("$.needsPurchase").value(true))
        .andExpect(jsonPath("$.assigneeMemberId").value(haram))
        .andExpect(jsonPath("$.visible").isEmpty());
  }

  @Test
  @DisplayName("NT15 민지가 필수 짐을 추가하면 모든 멤버에게 체크 안 한 값이 생기고 응답은 민지의 값이다")
  void 필수_짐_추가() throws Exception {
    create(kakaoMinji, "{\"category\":\"REQUIRED\",\"name\":\"여권\",\"location\":\"ON_BODY\"}")
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.category").value("REQUIRED"))
        .andExpect(jsonPath("$.location").value("ON_BODY"))
        .andExpect(jsonPath("$.weightG").value(50))
        .andExpect(jsonPath("$.checked").value(false));

    assertThat(
            jdbc.queryForList(
                """
                select concat_ws(' ', s.member_id, s.quantity, s.weight_g, s.weight_estimated,
                                 s.location, s.checked) from required_item_state s
                join item i on i.id = s.item_id where i.trip_id = ? order by s.member_id
                """,
                String.class,
                trip))
        .containsExactly(haram + " 1 50 t CHECKED f", minji + " 1 50 t ON_BODY f");
  }

  @Test
  void 나간_멤버에게는_값이_없고_품목에_없는_이름이면_무게가_비어_있다() throws Exception {
    jdbc.update("update member set left_at = now() where id = ?", haram);

    create(kakaoMinji, "{\"category\":\"REQUIRED\",\"name\":\"가족사진\"}")
        .andExpect(status().isCreated());

    assertThat(
            jdbc.queryForList(
                "select concat_ws(' ', member_id, weight_g, weight_estimated) from required_item_state where trip_id = ?",
                String.class,
                trip))
        .containsExactly(minji + " f");
  }

  @Test
  void 이름이_공백뿐이거나_20자를_넘거나_수량이_0이면_400이다() throws Exception {
    for (String body :
        new String[] {
          "{\"category\":\"PERSONAL\",\"name\":\"   \"}",
          "{\"category\":\"PERSONAL\",\"name\":\"" + "가".repeat(21) + "\"}",
          "{\"category\":\"PERSONAL\",\"name\":\"양말\",\"quantity\":0}",
          "{\"category\":\"PERSONAL\",\"name\":\"양말\",\"weightG\":-1}",
          "{\"name\":\"양말\"}",
          "{\"category\":\"SHARED\",\"name\":\"멀티탭\",\"location\":\"ON_BODY\"}",
          "{\"category\":\"SHARED\",\"name\":\"멀티탭\",\"assigneeMemberId\":999999}"
        }) {
      create(kakaoHaram, body)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
          .andExpect(jsonPath("$.message").value("입력한 내용을 다시 확인해 주세요."));
    }
  }

  @Test
  void 공용_짐을_비공개로_하거나_다른_짐에_담당이나_구매를_넣으면_400이다() throws Exception {
    create(kakaoHaram, "{\"category\":\"SHARED\",\"name\":\"멀티탭\",\"visible\":false}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("공용 짐은 늘 공개돼요."));
    create(kakaoHaram, "{\"category\":\"PERSONAL\",\"name\":\"양말\",\"needsPurchase\":true}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("공용 짐에서만 할 수 있어요."));
    create(
            kakaoHaram,
            "{\"category\":\"REQUIRED\",\"name\":\"여권\",\"assigneeMemberId\":" + minji + "}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("공용 짐에서만 할 수 있어요."));
  }

  @Test
  void 로그인하지_않으면_401_멤버가_아니면_404다() throws Exception {
    mvc.perform(
            post("/trips/{t}/items", publicId(trip))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"category\":\"PERSONAL\",\"name\":\"양말\"}"))
        .andExpect(status().isUnauthorized());
    long stranger = 40_000 + trip * 10 + 9;
    new TripFixtures(jdbc).user(stranger);

    create(stranger, "{\"category\":\"PERSONAL\",\"name\":\"양말\"}")
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
  }

  @Test
  void 내_개인_짐을_지우면_204다() throws Exception {
    long id = createdId(kakaoHaram, "{\"category\":\"PERSONAL\",\"name\":\"양말\"}");

    remove(kakaoHaram, id).andExpect(status().isNoContent());

    assertThat(exists(id)).isFalse();
  }

  @Test
  @DisplayName("NT16 준호가 민지의 개인 짐을 지우면 없는 ID와 같은 404이고 짐은 그대로다")
  void 남의_개인_짐_삭제는_404() throws Exception {
    long minjis =
        createdId(kakaoMinji, "{\"category\":\"PERSONAL\",\"name\":\"일기장\",\"visible\":true}");

    String others =
        remove(kakaoHaram, minjis)
            .andExpect(status().isNotFound())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String missing =
        remove(kakaoHaram, 987_654_321L)
            .andExpect(status().isNotFound())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(others).isEqualTo(missing).contains("ITEM_NOT_FOUND");
    assertThat(exists(minjis)).isTrue();
  }

  @Test
  @DisplayName("NT15 민지가 필수 짐을 지우면 하람이 체크한 값도 함께 사라진다")
  void 필수_짐_삭제() throws Exception {
    long id = createdId(kakaoHaram, "{\"category\":\"REQUIRED\",\"name\":\"여권\"}");
    jdbc.update("update required_item_state set checked = true where item_id = ?", id);

    remove(kakaoMinji, id).andExpect(status().isNoContent());

    assertThat(exists(id)).isFalse();
    assertThat(
            jdbc.queryForObject(
                "select count(*) from required_item_state where item_id = ?", Integer.class, id))
        .isZero();
  }

  @Test
  @DisplayName("NT15 공용 짐은 만든 사람이 아니어도 지운다")
  void 공용_짐_삭제() throws Exception {
    long id = createdId(kakaoHaram, "{\"category\":\"SHARED\",\"name\":\"멀티탭\"}");

    remove(kakaoMinji, id).andExpect(status().isNoContent());

    assertThat(exists(id)).isFalse();
  }

  @Test
  void 다른_방의_짐은_지울_수_없다() throws Exception {
    long id = createdId(kakaoHaram, "{\"category\":\"SHARED\",\"name\":\"멀티탭\"}");
    TripFixtures fixtures = new TripFixtures(jdbc);
    long otherTrip = fixtures.trip();
    fixtures.member(otherTrip, fixtures.user(kakaoHaram), "하람", null);

    mvc.perform(
            delete("/trips/{t}/items/{id}", publicId(otherTrip), id)
                .cookie(login(kakaoHaram))
                .with(csrf()))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("ITEM_NOT_FOUND"));
    assertThat(exists(id)).isTrue();
  }

  @Test
  void 삭제도_로그인하지_않으면_401_멤버가_아니면_404다() throws Exception {
    long id = createdId(kakaoHaram, "{\"category\":\"SHARED\",\"name\":\"멀티탭\"}");
    mvc.perform(delete("/trips/{t}/items/{id}", publicId(trip), id).with(csrf()))
        .andExpect(status().isUnauthorized());
    long stranger = 40_000 + trip * 10 + 9;
    new TripFixtures(jdbc).user(stranger);

    remove(stranger, id)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
    assertThat(exists(id)).isTrue();
  }

  @Test
  void 짐을_지울_때는_trip_행을_잠가_참여가_값_행을_만드는_동안_기다린다() throws Exception {
    long id = createdId(kakaoHaram, "{\"category\":\"REQUIRED\",\"name\":\"여권\"}");
    Cookie minjiLogin = login(kakaoMinji);
    CountDownLatch locked = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      // 참여(DefaultItemList.createRequiredStates)가 trip 행을 잠그고 필수 짐의 값 행을 만드는 중이다
      Future<?> join =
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
      Future<Integer> removal =
          pool.submit(
              () ->
                  mvc.perform(
                          delete("/trips/{t}/items/{id}", publicId(trip), id)
                              .cookie(minjiLogin)
                              .with(csrf()))
                      .andReturn()
                      .getResponse()
                      .getStatus());

      Thread.sleep(500);
      assertThat(removal.isDone()).as("참여의 잠금이 풀리기 전에는 지우지 않는다").isFalse();
      release.countDown();
      join.get(10, TimeUnit.SECONDS);
      assertThat(removal.get(10, TimeUnit.SECONDS)).isEqualTo(204);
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

  private ResultActions create(long kakaoUserId, String body) throws Exception {
    return mvc.perform(
        post("/trips/{t}/items", publicId(trip))
            .cookie(login(kakaoUserId))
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

  private ResultActions remove(long kakaoUserId, long itemId) throws Exception {
    return mvc.perform(
        delete("/trips/{t}/items/{id}", publicId(trip), itemId)
            .cookie(login(kakaoUserId))
            .with(csrf()));
  }

  private Cookie login(long kakaoUserId) throws Exception {
    return Sessions.login(mvc, kakaoUserId);
  }

  private long owner(String name) {
    return jdbc.queryForObject(
        "select owner_member_id from item where trip_id = ? and name = ?", Long.class, trip, name);
  }

  private boolean exists(long id) {
    return jdbc.queryForObject("select count(*) from item where id = ?", Integer.class, id) == 1;
  }
}
