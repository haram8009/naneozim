package com.naneozim.favorite;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.Concurrent;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 추천 제외 목록(S28 #451, F-02-08). 저장 목록에서 지우면 들어가고, 해제하거나 다시 저장하면 빠진다
@IntegrationTest
class RecommendationExclusionApiTest {

  static final String PATH = "/me/recommendation-exclusions";
  static final AtomicLong IDS = new AtomicLong(4_511_000_000L);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  long kakaoId;
  long userId;
  Cookie me;

  @BeforeEach
  void login() throws Exception {
    kakaoId = IDS.incrementAndGet();
    me = Sessions.login(mvc, kakaoId);
    userId =
        jdbc.queryForObject("select id from app_user where kakao_user_id = ?", Long.class, kakaoId);
  }

  @Test
  @DisplayName("AC-2-13 다시 추천하지 않기로 뺀 짐을 해제하면 다음 여행에서 다시 추천한다")
  void 추천_제외를_해제한다() throws Exception {
    list(me).andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
    tripWith("수제 엽서");
    tripWith("수제 엽서");
    long third = tripWith("수제 엽서");
    long itemId =
        ((Number) JsonPath.read(body(recommend(third, "")), "$.items[0].itemId")).longValue();
    recommend(third, "{\"itemId\":" + itemId + ",\"action\":\"EXCLUDE\"}")
        .andExpect(status().isOk());

    long next = tripWith("수제 엽서");
    recommend(next, "").andExpect(jsonPath("$.items").isEmpty());
    list(me)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].name").value("수제 엽서"));

    long id = exclusionIds(me).getFirst();
    release(me, id).andExpect(status().isNoContent());

    assertThat(names(me)).isEmpty();
    recommend(next, "").andExpect(jsonPath("$.items[0].name").value("수제 엽서"));
    release(me, id).andExpect(status().isNotFound());
  }

  @Test
  @DisplayName("F-02-08 저장 목록에서 지우면 추천하지 않고, 제외를 해제하면 다시 추천한다")
  void 저장_목록에서_지우면_추천에서_빠진다() throws Exception {
    long favorite = save(me, "수제 엽서");
    tripWith("수제 엽서");
    tripWith("수제 엽서");
    long trip = tripWith("수제 엽서");

    unsave(me, favorite).andExpect(status().isNoContent());

    assertThat(names(me)).containsExactly("수제 엽서");
    recommend(trip, "").andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
    release(me, exclusionIds(me).getFirst()).andExpect(status().isNoContent());
    recommend(trip, "").andExpect(jsonPath("$.items[0].name").value("수제 엽서"));
  }

  @Test
  @DisplayName("F-02-08 저장 목록에 다시 저장하면 그 짐의 제외만 풀린다")
  void 다시_저장하면_제외가_풀린다() throws Exception {
    unsave(me, save(me, "보조 배터리"));
    unsave(me, save(me, "My 머그"));
    unsave(me, save(me, "수제 엽서"));
    assertThat(names(me)).containsExactly("수제 엽서", "My 머그", "보조 배터리");

    // 띄어쓰기와 대소문자만 다르거나 품목이 같으면 같은 짐이다
    save(me, "my머그");
    assertThat(names(me)).containsExactly("수제 엽서", "보조 배터리");
    save(me, "보조배터리");
    assertThat(names(me)).containsExactly("수제 엽서");
  }

  @Test
  void 이미_저장한_짐이어도_다시_저장하면_제외가_풀린다() throws Exception {
    save(me, "머그");
    exclude("n:머그", "머그");

    add(me, "{\"clientRowId\":\"a\",\"name\":\"머그\"}")
        .andExpect(jsonPath("$.rows[0].result").value("ALREADY_SAVED"));

    assertThat(names(me)).isEmpty();
  }

  @Test
  @DisplayName("저장한 짐의 이름이나 품목을 고쳐 제외된 짐과 같아지면 그 짐의 제외만 풀린다")
  void 고쳐서_제외된_짐과_같아지면_제외가_풀린다() throws Exception {
    unsave(me, save(me, "보조배터리"));
    unsave(me, save(me, "머그"));
    unsave(me, save(me, "수제 엽서"));
    long favorite = save(me, "컵");

    update(favorite, "{\"version\":0,\"name\":\"머 그\"}").andExpect(status().isOk());
    assertThat(names(me)).containsExactly("수제 엽서", "보조배터리");

    long powerBank =
        jdbc.queryForObject("select id from catalog_item where name = '보조배터리'", Long.class);
    update(favorite, "{\"version\":1,\"catalogItemId\":" + powerBank + "}")
        .andExpect(status().isOk());
    assertThat(names(me)).containsExactly("수제 엽서");
  }

  @Test
  void 같은_짐으로_남거나_실패한_수정은_제외를_건드리지_않는다() throws Exception {
    long favorite = save(me, "컵");
    save(me, "수제 엽서");
    exclude("n:컵", "컵");
    exclude("n:머그", "머그");
    exclude("n:수제엽서", "수제 엽서");
    List<String> before = names(me);

    update(favorite, "{\"version\":0,\"name\":\"컵\"}").andExpect(status().isOk());
    update(favorite, "{\"version\":0,\"quantity\":2}").andExpect(status().isOk());
    update(favorite, "{\"version\":0,\"name\":\"머그\"}").andExpect(status().isConflict());
    update(favorite, "{\"version\":1,\"name\":\"머그\",\"catalogItemId\":987654321}")
        .andExpect(status().isBadRequest());
    update(favorite, "{\"version\":1,\"name\":\"수제엽서\"}").andExpect(status().isBadRequest());

    assertThat(names(me)).isEqualTo(before).hasSize(3);
  }

  @Test
  void 이미_제외한_짐을_저장_목록에서_지워도_제외는_하나다() throws Exception {
    long favorite = save(me, "머그");
    exclude("n:머그", "머그");

    unsave(me, favorite).andExpect(status().isNoContent());

    assertThat(names(me)).containsExactly("머그");
  }

  @Test
  void 저장이_실패하면_제외도_그대로다() throws Exception {
    unsave(me, save(me, "머그"));

    add(me, "{\"clientRowId\":\"a\",\"name\":\"머그\"},{\"clientRowId\":\"b\",\"name\":\" \"}")
        .andExpect(status().isBadRequest());

    assertThat(names(me)).containsExactly("머그");
  }

  @Test
  @DisplayName("남의 제외 목록은 보이지 않고, 해제와 저장 목록 삭제가 남의 제외를 바꾸지 않는다")
  void 남의_제외는_있는지도_드러나지_않는다() throws Exception {
    unsave(me, save(me, "표식 짐"));
    long mine = exclusionIds(me).getFirst();
    long favorite = save(me, "표식 머그");
    Cookie other = Sessions.login(mvc, IDS.incrementAndGet());

    assertThat(body(list(other))).doesNotContain("표식");
    assertThat(body(release(other, mine).andExpect(status().isNotFound())))
        .isEqualTo(body(release(other, 9_000_000_000L).andExpect(status().isNotFound())))
        .contains("ITEM_NOT_FOUND");
    save(other, "표식 짐");
    unsave(other, favorite).andExpect(status().isNotFound());
    long theirs = save(other, "컵");
    unsave(other, save(other, "표식 짐"));
    mvc.perform(
            patch(FavoriteItemApiTest.PATH + "/{id}", theirs)
                .cookie(other)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0,\"name\":\"표식 짐\"}"))
        .andExpect(status().isOk());

    assertThat(names(me)).containsExactly("표식 짐");
    assertThat(names(other)).isEmpty();
  }

  @Test
  @DisplayName("두 기기에서 저장과 삭제가 겹쳐도 한 짐이 저장 목록과 제외 목록에 함께 있지 않다")
  void 저장과_삭제가_겹쳐도_한쪽에만_있다() throws Exception {
    Cookie phone = Sessions.login(mvc, kakaoId);
    for (int round = 0; round < 20; round++) {
      long favorite = save(me, "머그");

      List<Integer> statuses =
          Concurrent.atOnce(
              List.<Callable<Integer>>of(
                  () -> code(unsave(me, favorite)),
                  () -> code(add(phone, "{\"clientRowId\":\"a\",\"name\":\"머그\"}"))));

      assertThat(statuses).containsExactly(204, 200);
      assertThat(
              jdbc.queryForObject(
                  """
                  select (select count(*) from favorite_item where user_id = ?)
                    + (select count(*) from recommendation_exclusion where user_id = ?)
                  """,
                  Long.class,
                  userId,
                  userId))
          .isEqualTo(1);
    }
  }

  @Test
  void 로그인이_없으면_401이고_CSRF_토큰이_없으면_403이다() throws Exception {
    mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
    mvc.perform(delete(PATH + "/1").with(csrf())).andExpect(status().isUnauthorized());
    mvc.perform(delete(PATH + "/1").cookie(me)).andExpect(status().isForbidden());
  }

  @Test
  void 지워진_계정의_세션으로는_모두_401이다() throws Exception {
    exclude("n:머그", "머그");
    long id = exclusionIds(me).getFirst();
    jdbc.update("delete from app_user where id = ?", userId);

    list(me).andExpect(status().isUnauthorized());
    release(me, id).andExpect(status().isUnauthorized());
  }

  private long tripWith(String item) throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    long trip = fixtures.trip();
    jdbc.update("update trip set beta_cohort = 'REAL' where id = ?", trip);
    fixtures.member(trip, userId, "하람", null);
    send(
            me,
            "/trips/" + publicId(trip) + "/items",
            "{\"category\":\"PERSONAL\",\"name\":\"" + item + "\",\"quantity\":1}")
        .andExpect(status().isCreated());
    return trip;
  }

  private ResultActions recommend(long trip, String rows) throws Exception {
    return send(
        me, "/trips/" + publicId(trip) + "/me/item-recommendations", "{\"rows\":[" + rows + "]}");
  }

  private void exclude(String key, String name) {
    jdbc.update(
        "insert into recommendation_exclusion (user_id, identity_key, name) values (?, ?, ?)",
        userId,
        key,
        name);
  }

  private ResultActions list(Cookie who) throws Exception {
    return mvc.perform(get(PATH).cookie(who));
  }

  private ResultActions release(Cookie who, long id) throws Exception {
    return mvc.perform(delete(PATH + "/{id}", id).cookie(who).with(csrf()));
  }

  private ResultActions add(Cookie who, String rows) throws Exception {
    return send(who, FavoriteItemApiTest.PATH, "{\"rows\":[" + rows + "]}");
  }

  private long save(Cookie who, String name) throws Exception {
    ResultActions saved = add(who, "{\"clientRowId\":\"a\",\"name\":\"" + name + "\"}");
    return ((Number) JsonPath.read(body(saved), "$.rows[0].item.id")).longValue();
  }

  private ResultActions unsave(Cookie who, long id) throws Exception {
    return mvc.perform(delete(FavoriteItemApiTest.PATH + "/{id}", id).cookie(who).with(csrf()));
  }

  private ResultActions update(long id, String body) throws Exception {
    return mvc.perform(
        patch(FavoriteItemApiTest.PATH + "/{id}", id)
            .cookie(me)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private ResultActions send(Cookie who, String path, String body) throws Exception {
    return mvc.perform(
        post(path).cookie(who).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
  }

  private List<String> names(Cookie who) throws Exception {
    return JsonPath.read(body(list(who)), "$.items[*].name");
  }

  private List<Long> exclusionIds(Cookie who) throws Exception {
    List<Number> ids = JsonPath.read(body(list(who)), "$.items[*].id");
    return ids.stream().map(Number::longValue).toList();
  }

  private static int code(ResultActions result) {
    return result.andReturn().getResponse().getStatus();
  }

  private static String body(ResultActions result) throws Exception {
    return result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
  }
}
