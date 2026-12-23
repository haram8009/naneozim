package com.naneozim.onboarding;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.Concurrent;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.LockWaits;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 처음 짐 고르기에 자주 챙기는 짐을 더한다(S28 #451, F-02-06·07, GET·POST /trips/{t}/me/initial-items)
@IntegrationTest
class InitialFavoritesApiTest {

  static final AtomicLong IDS = new AtomicLong(4_512_000_000L);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired DataSource dataSource;

  TripFixtures fixtures;
  long trip;
  long user;
  long me;
  long host;
  Cookie mine;
  Cookie theirs;

  @BeforeEach
  void setUp() throws Exception {
    fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    long kakaoMe = IDS.incrementAndGet();
    long kakaoHost = IDS.incrementAndGet();
    user = fixtures.user(kakaoMe);
    me = fixtures.member(trip, user, "민지", null);
    host = fixtures.member(trip, fixtures.user(kakaoHost), "하람", null);
    jdbc.update("update trip set host_member_id = ? where id = ?", host, trip);
    // 여행지 추천으로 수영복 등이 나오는 방
    jdbc.update(
        "insert into trip_recommendation (trip_id, status, tags) values (?, 'READY', '{WATER,HOT}')",
        trip);
    mine = Sessions.login(mvc, kakaoMe);
    theirs = Sessions.login(mvc, kakaoHost);
  }

  @Test
  @DisplayName("AC-2-08 자주 챙기는 짐 → 여행지 → 기본 짐 순서로 같은 품목은 한 번만 주고, 이전 화면의 items는 그대로다")
  void 세_출처를_순서대로_중복_없이_준다() throws Exception {
    List<Map<String, Object>> before = JsonPath.read(body(initial(mine)), "$.items");
    favorite(mine, "수영복", ",\"quantity\":3,\"location\":\"CABIN\"");
    favorite(mine, "내 상의", ",\"catalogItemId\":" + catalogId("상의"));
    favorite(mine, "수제 엽서", "");

    String body = body(initial(mine));

    assertThat((List<Map<String, Object>>) JsonPath.read(body, "$.items")).isEqualTo(before);
    List<Map<String, Object>> candidates = candidates(body);
    List<Object> sources = candidates.stream().map(c -> c.get("source")).distinct().toList();
    assertThat(sources).containsExactly("FAVORITE", "SUGGESTED", "DEFAULT");
    assertThat(sources).as("출처끼리 이어져 있다").hasSize(3);
    assertThat(candidates).hasSize(before.size() + 1);
    assertThat(candidates.stream().map(c -> c.get("catalogItemId")).filter(id -> id != null))
        .doesNotHaveDuplicates();
    assertThat(named(candidates, "수영복"))
        .containsEntry("source", "FAVORITE")
        .containsEntry("quantity", 3)
        .containsEntry("location", "CABIN")
        .containsEntry("selected", true)
        .containsEntry("alreadyAdded", false);
    assertThat(named(candidates, "수제 엽서")).containsEntry("catalogItemId", null);
    assertThat(candidates).noneMatch(c -> c.get("name").equals("상의"));
  }

  @Test
  @DisplayName("F-02-06 저장한 짐과 기본 짐은 선택, 여행지 추천과 이미 등록한 짐은 미선택이다")
  void 기본_선택과_이미_등록됨을_정한다() throws Exception {
    favorite(mine, "수제 엽서", "");
    favorite(mine, "삼각대", "");
    addPersonal(mine, "수제엽서");
    addPersonal(mine, "상의");
    addPersonal(theirs, "삼각대");

    List<Map<String, Object>> candidates = candidates(body(initial(mine)));

    for (Map<String, Object> c : candidates) {
      boolean added = List.of("수제 엽서", "상의").contains(c.get("name"));
      assertThat(c).containsEntry("alreadyAdded", added);
      assertThat(c)
          .as("%s", c)
          .containsEntry("selected", !added && !c.get("source").equals("SUGGESTED"));
    }
    assertThat(named(candidates, "삼각대")).as("남의 짐은 세지 않는다").containsEntry("alreadyAdded", false);
  }

  @Test
  @DisplayName("F-02-06 저장한 짐은 여행 수 많은 것 → 최근에 쓴 것 → 이름 순서다")
  void 여행_수와_최근_사용과_이름으로_정렬한다() throws Exception {
    for (String name : List.of("다 안 쓴 짐", "가 안 쓴 짐", "한 번 오래전", "한 번 최근", "두 여행", "모의 방만")) {
      favorite(mine, name, "");
    }
    long first = realTrip("REAL");
    long second = realTrip("REAL");
    long demo = realTrip("DEMO");
    used(first, "두 여행", "FAVORITE", 50);
    used(second, "두 여행", "DIRECT", 50);
    used(first, "한 번 오래전", "DIRECT", 40);
    used(first, "한 번 최근", "DIRECT", 30);
    // 같은 여행에 여러 번 넣어도 한 번이고, 모의 방과 자동으로 담긴 짐은 세지 않는다
    used(first, "한 번 최근", "DIRECT", 30);
    used(demo, "모의 방만", "DIRECT", 1);
    used(second, "가 안 쓴 짐", "DEFAULT_AUTO", 1);

    assertThat(
            candidates(body(initial(mine))).stream()
                .filter(c -> c.get("source").equals("FAVORITE"))
                .map(c -> c.get("name")))
        .containsExactly("두 여행", "한 번 최근", "한 번 오래전", "가 안 쓴 짐", "다 안 쓴 짐", "모의 방만");
  }

  @Test
  @DisplayName("고른 뒤에는 저장한 짐만 주어 전체보기에서 다시 추가할 수 있다")
  void 고른_뒤에는_저장한_짐만_준다() throws Exception {
    favorite(mine, "수제 엽서", "");
    choose(mine, "{\"catalogItemIds\":[]}").andExpect(status().isNoContent());
    addPersonal(mine, "수제 엽서");

    initial(mine)
        .andExpect(jsonPath("$.pending").value(false))
        .andExpect(jsonPath("$.items").isEmpty())
        .andExpect(jsonPath("$.candidates.length()").value(1))
        .andExpect(jsonPath("$.candidates[0].name").value("수제 엽서"))
        .andExpect(jsonPath("$.candidates[0].alreadyAdded").value(true))
        .andExpect(jsonPath("$.candidates[0].selected").value(false));
  }

  @Test
  @DisplayName("남의 저장 목록은 후보에 나오지 않고 저장한 짐이 없으면 그 영역도 없다")
  void 남의_저장_목록은_보이지_않는다() throws Exception {
    favorite(theirs, "비밀 일기장", "");
    String body = body(initial(mine));
    assertThat(body).doesNotContain("비밀");
    assertThat(candidates(body)).noneMatch(c -> c.get("source").equals("FAVORITE"));
  }

  @Test
  @DisplayName("AC-2-09·EX-2-08 저장한 짐과 기본 짐을 함께 만들고 만들지 못한 저장한 짐만 알린다")
  void 저장한_짐을_함께_고르면_행별_결과를_준다() throws Exception {
    flies();
    long card = favorite(mine, "수제 엽서", ",\"quantity\":2");
    long gas = favorite(mine, "부탄가스", "");
    long top = catalogId("상의");

    choose(
            mine,
            "{\"catalogItemIds\":[%d],\"favorites\":[%s,%s]}"
                .formatted(top, row("a", card, ",\"quantity\":5"), row("b", gas, "")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rows[0].result").value("CREATED"))
        .andExpect(jsonPath("$.rows[0].findings").isArray())
        .andExpect(jsonPath("$.rows[1].result").value("REJECTED"))
        .andExpect(jsonPath("$.rows[1].code").value("CARRIAGE_PROHIBITED"));

    assertThat(
            jdbc.queryForList(
                "select name || ' ' || quantity || ' ' || registration_source from item"
                    + " where owner_member_id = ? and not visible and not checked order by id",
                String.class,
                me))
        .satisfiesExactlyInAnyOrder(
            s -> assertThat(s).startsWith("상의 ").endsWith("DEFAULT_AUTO"),
            s -> assertThat(s).isEqualTo("수제 엽서 5 FAVORITE"));
    initial(mine).andExpect(jsonPath("$.pending").value(false));
  }

  @Test
  void 저장한_짐을_만들었을_때_확정을_푼다() throws Exception {
    long card = favorite(mine, "수제 엽서", "");
    jdbc.update("update member set confirmed_at = now() where id = ?", me);
    choose(mine, favorites(row("a", card, ""))).andExpect(status().isOk());
    assertThat(
            jdbc.queryForObject(
                "select confirmed_at is null from member where id = ?", Boolean.class, me))
        .isTrue();
  }

  @Test
  @DisplayName("같은 선택을 다시 보내면 처음 만든 짐을 알려 주고, 다른 기기의 다른 선택은 만들지 않는다")
  void 이미_골랐으면_만들지_않고_처음_결과를_준다() throws Exception {
    long card = favorite(mine, "수제 엽서", "");
    long tripod = favorite(mine, "삼각대", "");
    String first = body(choose(mine, favorites(row("a", card, ""))));

    assertThat(body(choose(mine, favorites(row("a", card, ""))))).isEqualTo(first);
    choose(mine, favorites(row("a", tripod, ""), row("b", tripod, "")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rows[0].result").value("SKIPPED"))
        .andExpect(jsonPath("$.rows[1].result").value("SKIPPED"));
    choose(mine, "{\"catalogItemIds\":[],\"favorites\":null}").andExpect(status().isNoContent());
    assertThat(items()).isOne();
  }

  @Test
  void 같은_선택을_동시에_보내도_한_벌만_만들고_결과가_같다() throws Exception {
    long card = favorite(mine, "수제 엽서", "");
    long top = catalogId("상의");
    Callable<String> send =
        () ->
            body(
                choose(
                    mine,
                    "{\"catalogItemIds\":[%d],\"favorites\":[%s]}"
                        .formatted(top, row("a", card, ""))));
    List<String> bodies = Concurrent.atOnce(Collections.nCopies(4, send));
    assertThat(bodies.stream().distinct()).hasSize(1);
    assertThat(bodies.getFirst()).contains("CREATED");
    assertThat(items()).isEqualTo(2);
  }

  @Test
  void 입력이_틀리면_400이고_고르기_전_그대로다() throws Exception {
    long card = favorite(mine, "수제 엽서", "");
    for (String json :
        List.of(
            favorites(row("a", card, ""), row("a", card, "")),
            favorites(row("a", card, ",\"quantity\":0")),
            favorites("null"),
            "{\"catalogItemIds\":[999999999],\"favorites\":[" + row("a", card, "") + "]}")) {
      choose(mine, json)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }
    assertThat(items()).isZero();
    initial(mine).andExpect(jsonPath("$.pending").value(true));
  }

  @Test
  void 처음에_저장하지_못한_행도_다시_보내면_만들지_않고_SKIPPED다() throws Exception {
    long broken = favorite(mine, "깨진 후보", "");
    // DB 제약이 한 행만 거절하는 상황. 다른 테스트의 짐에는 걸리지 않는 이름이다
    jdbc.execute(
        "alter table item add constraint test_initial_ck check (name <> '깨진 후보') not valid");
    try {
      choose(mine, favorites(row("a", broken, "")))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.rows[0].result").value("FAILED"));
    } finally {
      jdbc.execute("alter table item drop constraint test_initial_ck");
    }
    choose(mine, favorites(row("a", broken, "")))
        .andExpect(jsonPath("$.rows[0].result").value("SKIPPED"))
        .andExpect(jsonPath("$.rows[0].itemId").isEmpty());
    assertThat(items()).isZero();
  }

  @Test
  void 저장한_짐을_빈_배열로_보내면_200이고_행이_없다() throws Exception {
    choose(mine, favorites())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rows.length()").value(0));
  }

  @Test
  @DisplayName("저장 목록에서 지워 추천에서 뺀 짐도 여행지 추천과 기본 짐 후보에는 남는다")
  void 추천_제외는_처음_고르기_후보에_적용하지_않는다() throws Exception {
    for (String name : List.of("수영복", "상의")) {
      long id = favorite(mine, name, "");
      mvc.perform(delete("/me/favorite-items/{id}", id).cookie(mine).with(csrf()))
          .andExpect(status().isNoContent());
    }
    List<Map<String, Object>> candidates = candidates(body(initial(mine)));
    assertThat(named(candidates, "수영복")).containsEntry("source", "SUGGESTED");
    assertThat(named(candidates, "상의")).containsEntry("source", "DEFAULT");
  }

  @Test
  void 저장한_짐을_보내지_않으면_지금처럼_204이고_본문이_없다() throws Exception {
    choose(mine, "{\"catalogItemIds\":[" + catalogId("상의") + "]}")
        .andExpect(status().isNoContent())
        .andExpect(content().string(""));
    assertThat(items()).isOne();
  }

  @Test
  void 내보내기를_기다렸으면_만들지_않고_404다() throws Exception {
    long card = favorite(mine, "수제 엽서", "");
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try (Connection blocker = dataSource.getConnection()) {
      blocker.setAutoCommit(false);
      try {
        LockWaits.run(blocker, "select id from trip where id = " + trip + " for update");
        Future<MockHttpServletResponse> out =
            pool.submit(
                () ->
                    mvc.perform(
                            delete("/trips/{t}/members/{m}", publicId(trip), me)
                                .cookie(theirs)
                                .with(csrf()))
                        .andReturn()
                        .getResponse());
        LockWaits.await(jdbc, 1);
        Future<MockHttpServletResponse> late =
            pool.submit(
                () -> choose(mine, favorites(row("a", card, ""))).andReturn().getResponse());
        LockWaits.await(jdbc, 2);
        blocker.rollback();
        assertThat(out.get(20, TimeUnit.SECONDS).getStatus()).isEqualTo(204);
        assertThat(late.get(20, TimeUnit.SECONDS).getStatus()).isEqualTo(404);
      } finally {
        blocker.rollback();
      }
    } finally {
      pool.shutdownNow();
    }
    assertThat(items()).isZero();
  }

  @Test
  void 처음_짐을_고를_때도_확인해서_보낸_조건만_쓴다() throws Exception {
    flies();
    long id = favorite(mine, "보조배터리", ",\"location\":\"CABIN\",\"conditions\":{\"batteryWh\":200}");
    choose(mine, favorites(row("a", id, ""), row("b", id, ",\"conditions\":{\"batteryWh\":200}")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rows[0].result").value("CREATED"))
        .andExpect(jsonPath("$.rows[0].findings[0]").value("CONDITION_REQUIRED"))
        .andExpect(jsonPath("$.rows[1].code").value("CARRIAGE_PROHIBITED"));
  }

  private static String row(String clientRowId, long favoriteId, String more) {
    return "{\"clientRowId\":\"%s\",\"favoriteId\":%d".formatted(clientRowId, favoriteId)
        + more
        + "}";
  }

  private static String favorites(String... rows) {
    return "{\"catalogItemIds\":[],\"favorites\":[" + String.join(",", rows) + "]}";
  }

  private ResultActions initial(Cookie who) throws Exception {
    return mvc.perform(get("/trips/{t}/me/initial-items", publicId(trip)).cookie(who))
        .andExpect(status().isOk());
  }

  private ResultActions choose(Cookie who, String json) throws Exception {
    return mvc.perform(
        post("/trips/{t}/me/initial-items", publicId(trip))
            .cookie(who)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(json));
  }

  private long favorite(Cookie who, String name, String more) throws Exception {
    String body =
        body(
            mvc.perform(
                    post("/me/favorite-items")
                        .cookie(who)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                            "{\"rows\":[{\"clientRowId\":\"a\",\"name\":\""
                                + name
                                + "\""
                                + more
                                + "}]}"))
                .andExpect(status().isOk()));
    return ((Number) JsonPath.read(body, "$.rows[0].item.id")).longValue();
  }

  private void addPersonal(Cookie who, String name) throws Exception {
    mvc.perform(
            post("/trips/{t}/items", publicId(trip))
                .cookie(who)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"category\":\"PERSONAL\",\"name\":\"" + name + "\"}"))
        .andExpect(status().isCreated());
  }

  /** 내가 다녀온 다른 방의 내 멤버 ID. */
  private long realTrip(String cohort) {
    long other = fixtures.trip();
    jdbc.update("update trip set beta_cohort = ? where id = ?", cohort, other);
    return fixtures.member(other, user, "민지", null);
  }

  private void used(long member, String name, String source, int daysAgo) {
    jdbc.update(
        """
        insert into item (trip_id, category, name, owner_member_id, quantity, weight_estimated,
                          visible, checked, version, registration_source, created_at, updated_at)
        select trip_id, 'PERSONAL', ?, id, 1, false, false, false, 0, ?,
               now() - make_interval(days => ?), now()
        from member where id = ?
        """,
        name,
        source,
        daysAgo,
        member);
  }

  private void flies() {
    jdbc.update(
        "insert into member_baggage (member_id, no_flight, cabin_allowance_g, checked_allowance_g,"
            + " updated_at) values (?, false, 10000, 20000, now())",
        me);
  }

  private static List<Map<String, Object>> candidates(String body) {
    return JsonPath.read(body, "$.candidates");
  }

  private static Map<String, Object> named(List<Map<String, Object>> candidates, String name) {
    return candidates.stream().filter(c -> c.get("name").equals(name)).findFirst().orElseThrow();
  }

  private static String body(ResultActions result) throws Exception {
    return result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
  }

  private long catalogId(String name) {
    return jdbc.queryForObject("select id from catalog_item where name = ?", Long.class, name);
  }

  private long items() {
    return jdbc.queryForObject(
        "select count(*) from item where owner_member_id = ?", Long.class, me);
  }
}
