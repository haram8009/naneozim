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
import com.naneozim.support.LockWaits;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 자주 챙기는 짐을 여행에 다시 추가한다(S28 #451, F-02-07, POST /trips/{t}/items/batch)
@IntegrationTest
class FavoriteCopyApiTest {

  static final AtomicLong IDS = new AtomicLong(4_513_000_000L);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired DataSource dataSource;

  long trip;
  long me;
  long friend;
  Cookie mine;
  Cookie theirs;
  String key;

  @BeforeEach
  void setUp() throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    long kakaoMe = IDS.incrementAndGet();
    long kakaoFriend = IDS.incrementAndGet();
    me = fixtures.member(trip, fixtures.user(kakaoMe), "하람", null);
    friend = fixtures.member(trip, fixtures.user(kakaoFriend), "민지", null);
    jdbc.update("update trip set host_member_id = ? where id = ?", friend, trip);
    jdbc.update(
        "insert into member_baggage (member_id, no_flight, cabin_allowance_g, checked_allowance_g,"
            + " updated_at) values (?, false, 10000, 20000, now())",
        me);
    mine = Sessions.login(mvc, kakaoMe);
    theirs = Sessions.login(mvc, kakaoFriend);
    key = UUID.randomUUID().toString();
  }

  @Test
  @DisplayName("AC-2-09 저장한 값을 복사하고 고친 수량·위치·조건을 얹어 비공개·체크 안 된 내 개인 짐으로 만든다")
  void 저장한_값과_고친_값으로_만든다() throws Exception {
    long card = favorite(mine, "수제 엽서", ",\"quantity\":2,\"weightG\":350,\"location\":\"ON_BODY\"");
    long battery = favorite(mine, "보조배터리", ",\"location\":\"CHECKED\"");

    String body =
        content(
            add(
                    mine,
                    key,
                    row("a", card, ""),
                    row(
                        "b",
                        battery,
                        ",\"quantity\":3,\"location\":\"CABIN\",\"conditions\":{\"batteryWh\":37}"),
                    row("c", card, ",\"location\":null,\"conditions\":null"))
                .andExpect(status().isOk()));

    assertThat(results(body)).containsExactly("CREATED", "CREATED", "CREATED");
    assertThat(item(body, 0))
        .containsEntry("name", "수제 엽서")
        .containsEntry("quantity", 2)
        .containsEntry("weight_g", 350)
        .containsEntry("weight_source", "USER")
        .containsEntry("location", "ON_BODY")
        .containsEntry("visible", false)
        .containsEntry("checked", false)
        .containsEntry("registration_source", "FAVORITE")
        .containsEntry("owner_member_id", me);
    assertThat(item(body, 1))
        .containsEntry("quantity", 3)
        .containsEntry("weight_g", 200)
        .containsEntry("weight_source", "CATALOG")
        .containsEntry("location", "CABIN")
        .containsEntry("wh", "37");
    assertThat(item(body, 2)).containsEntry("location", null);
    // 저장한 조건을 내 짐 응답이 그대로 읽는다
    mvc.perform(get("/trips/{t}/me/items", publicId(trip)).cookie(mine))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$..conditions.batteryWh").value(37));
  }

  @Test
  @DisplayName("F-02-07 저장한 조건은 확인한 값을 보냈을 때만 쓰고, 이 여행의 규칙으로 다시 검사한다")
  void 확인하지_않은_저장_조건은_쓰지_않는다() throws Exception {
    long battery =
        favorite(mine, "보조배터리", ",\"location\":\"CABIN\",\"conditions\":{\"batteryWh\":200}");

    String body =
        content(
            add(
                    mine,
                    key,
                    row("a", battery, ""),
                    row("b", battery, ",\"conditions\":{\"batteryWh\":200}"),
                    row("c", battery, ",\"conditions\":{\"batteryWh\":37}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[0].findings[0]").value("CONDITION_REQUIRED"))
                .andExpect(jsonPath("$.rows[1].code").value("CARRIAGE_PROHIBITED")));

    assertThat(results(body)).containsExactly("CREATED", "REJECTED", "CREATED");
    assertThat(item(body, 0)).containsEntry("wh", null);
    assertThat(item(body, 2)).containsEntry("wh", "37");
  }

  @Test
  @DisplayName("AC-2-12 저장 목록을 고치거나 지워도 만든 짐은 그대로다")
  void 만든_뒤에는_저장_목록과_이어지지_않는다() throws Exception {
    long card = favorite(mine, "수제 엽서", ",\"quantity\":2");
    String body = content(add(mine, key, row("a", card, "")));

    mvc.perform(
            patch("/me/favorite-items/{id}", card)
                .cookie(mine)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0,\"quantity\":9}"))
        .andExpect(status().isOk());
    deleteFavorite(card);

    assertThat(item(body, 0)).containsEntry("quantity", 2);
  }

  @Test
  @DisplayName("EX-2-06 이미 등록한 짐과 같은 요청 안의 같은 짐도 따로 만들고 수량 제한은 모두 합쳐 본다")
  void 이미_있어도_따로_만들고_합산한다() throws Exception {
    long battery = favorite(mine, "보조배터리", ",\"quantity\":3,\"location\":\"CABIN\"");
    add(mine, key, row("a", battery, "")).andExpect(status().isOk());

    String body =
        content(
            add(
                mine,
                UUID.randomUUID().toString(),
                row("a", battery, ""),
                row("b", battery, ",\"quantity\":1")));

    assertThat(results(body)).containsExactly("CREATED", "CREATED");
    assertThat(items()).isEqualTo(3);
    List<List<String>> findings = JsonPath.read(body, "$.rows[*].findings");
    assertThat(findings).allSatisfy(codes -> assertThat(codes).contains("QUANTITY_EXCEEDED"));
  }

  @Test
  @DisplayName("AC-2-10·EX-2-07 기본 위치에 실을 수 없으면 만들고 위치를 바꾸라는 사유를 준다")
  void 실을_수_없는_위치면_사유를_준다() throws Exception {
    long battery = favorite(mine, "보조배터리", ",\"location\":\"CHECKED\"");
    add(mine, key, row("a", battery, ""))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rows[0].result").value("CREATED"))
        .andExpect(jsonPath("$.rows[0].findings[0]").value("INVALID_LOCATION"));
  }

  @Test
  void 항공편이_없으면_만들고_사유는_null이다() throws Exception {
    jdbc.update(
        "update member_baggage set no_flight = true, cabin_allowance_g = null,"
            + " checked_allowance_g = null where member_id = ?",
        me);
    long battery = favorite(mine, "보조배터리", ",\"location\":\"CHECKED\"");
    String body = content(add(mine, key, row("a", battery, "")).andExpect(status().isOk()));
    assertThat(results(body)).containsExactly("CREATED");
    assertThat((Object) JsonPath.read(body, "$.rows[0].findings")).isNull();
  }

  @Test
  @DisplayName("EX-2-08 어디에도 실을 수 없는 짐과 지운 짐만 빼고 만들며, 값을 고치면 같은 키로 다시 할 수 있다")
  void 실패한_행만_알리고_다시_할_수_있다() throws Exception {
    long gas = favorite(mine, "부탄가스", "");
    long battery = favorite(mine, "보조배터리", ",\"location\":\"CABIN\"");
    long card = favorite(mine, "수제 엽서", "");
    long gone = favorite(mine, "삼각대", "");
    deleteFavorite(gone);

    String tooBig = row("b", battery, ",\"conditions\":{\"batteryWh\":200}");
    String body =
        content(
            add(mine, key, row("a", gas, ""), tooBig, row("c", card, ""), row("d", gone, ""))
                .andExpect(status().isOk()));
    assertThat(results(body)).containsExactly("REJECTED", "REJECTED", "CREATED", "REJECTED");
    assertThat((List<String>) JsonPath.read(body, "$.rows[*].code"))
        .containsExactly("CARRIAGE_PROHIBITED", "CARRIAGE_PROHIBITED", null, "ITEM_NOT_FOUND");
    assertThat(items()).isOne();

    String retry = content(add(mine, key, row("b", battery, ",\"conditions\":{\"batteryWh\":37}")));
    assertThat(results(retry)).containsExactly("CREATED");
    assertThat(items()).isEqualTo(2);
  }

  @Test
  void 저장하다_실패한_행만_FAILED이고_나머지는_만든다() throws Exception {
    long broken = favorite(mine, "깨진 짐", "");
    long card = favorite(mine, "수제 엽서", "");
    // DB 제약이 한 행만 거절하는 상황. 다른 테스트의 짐에는 걸리지 않는 이름이다
    jdbc.execute("alter table item add constraint test_broken_ck check (name <> '깨진 짐') not valid");
    try {
      String body = content(add(mine, key, row("a", broken, ""), row("b", card, "")));
      assertThat(results(body)).containsExactly("FAILED", "CREATED");
      assertThat((List<Object>) JsonPath.read(body, "$.rows[*].itemId")).first().isNull();
    } finally {
      jdbc.execute("alter table item drop constraint test_broken_ck");
    }
    assertThat(results(content(add(mine, key, row("a", broken, ""), row("b", card, "")))))
        .containsExactly("CREATED", "CREATED");
    assertThat(items()).isEqualTo(2);
  }

  @Test
  void 만든_짐이_있을_때만_확정을_푼다() throws Exception {
    long gas = favorite(mine, "부탄가스", "");
    long card = favorite(mine, "수제 엽서", "");
    confirm();
    add(mine, key, row("a", gas, "")).andExpect(status().isOk());
    assertThat(confirmed()).isTrue();

    add(mine, key, row("a", gas, ""), row("b", card, "")).andExpect(status().isOk());
    assertThat(confirmed()).isFalse();

    // 다시 확정한 뒤 늦게 온 재전송은 아무것도 만들지 않으니 확정도 그대로다
    confirm();
    add(mine, key, row("a", gas, ""), row("b", card, "")).andExpect(status().isOk());
    assertThat(confirmed()).isTrue();
  }

  @Test
  @DisplayName("남의 저장 목록은 없는 ID와 같은 결과이고, 친구 화면과 짐에는 내 것이 드러나지 않는다")
  void 남의_저장_목록과_비공개_짐은_드러나지_않는다() throws Exception {
    long secret = favorite(theirs, "비밀 일기장", "");
    String other = content(add(mine, key, row("a", secret, "")));
    String missing = content(add(mine, key, row("a", 999_999_999L, "")));
    assertThat(other).isEqualTo(missing).doesNotContain("비밀");
    assertThat(results(other)).containsExactly("REJECTED");

    long card = favorite(mine, "몰래 엽서", "");
    add(mine, key, row("a", card, "")).andExpect(status().isOk());
    for (String path : List.of("/trips/{t}/members/{m}/items", "/trips/{t}")) {
      String seen = content(mvc.perform(get(path, publicId(trip), me).cookie(theirs)));
      assertThat(seen).doesNotContain("몰래 엽서");
    }
  }

  @Test
  void 같은_키로_다시_보내면_저장_목록이_바뀌거나_짐을_지웠어도_처음_결과를_준다() throws Exception {
    long card = favorite(mine, "수제 엽서", "");
    String first = content(add(mine, key, row("a", card, "")));
    deleteFavorite(card);
    assertThat(content(add(mine, key, row("a", card, "")))).isEqualTo(first);

    int id = JsonPath.read(first, "$.rows[0].itemId");
    mvc.perform(delete("/trips/{t}/items/{i}", publicId(trip), id).cookie(mine).with(csrf()))
        .andExpect(status().isNoContent());
    add(mine, key, row("a", card, ""))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rows[0].result").value("CREATED"))
        .andExpect(jsonPath("$.rows[0].itemId").value(id))
        .andExpect(jsonPath("$.rows[0].findings").isEmpty());
    assertThat(items()).isZero();
  }

  @Test
  void 만든_행을_같은_키에_다른_내용으로_보내면_409이고_다른_행도_만들지_않는다() throws Exception {
    long card = favorite(mine, "수제 엽서", "");
    add(mine, key, row("a", card, "")).andExpect(status().isOk());
    for (String changed :
        List.of(row("a", card, ",\"quantity\":2"), row("a", card, ",\"location\":null"))) {
      add(mine, key, row("z", card, ""), changed)
          .andExpect(status().isConflict())
          .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"))
          .andExpect(jsonPath("$.latest").doesNotExist());
    }
    assertThat(items()).isOne();
  }

  @Test
  void 같은_요청을_동시에_보내도_한_벌만_만들고_결과가_같다() throws Exception {
    long card = favorite(mine, "수제 엽서", "");
    long tripod = favorite(mine, "삼각대", "");
    Callable<String> send = () -> content(add(mine, key, row("a", card, ""), row("b", tripod, "")));
    List<String> bodies = Concurrent.atOnce(Collections.nCopies(5, send));
    assertThat(bodies.stream().distinct()).hasSize(1);
    assertThat(results(bodies.getFirst())).containsExactly("CREATED", "CREATED");
    assertThat(items()).isEqualTo(2);
  }

  @Test
  void 저장_목록_삭제와_20회_겹쳐도_500이_없고_결과와_짐이_맞는다() throws Exception {
    for (int round = 0; round < 20; round++) {
      setUp();
      long card = favorite(mine, "수제 엽서", "");
      List<MockHttpServletResponse> responses =
          Concurrent.atOnce(
              List.<Callable<MockHttpServletResponse>>of(
                  () -> add(mine, key, row("a", card, "")).andReturn().getResponse(),
                  () ->
                      mvc.perform(delete("/me/favorite-items/{id}", card).cookie(mine).with(csrf()))
                          .andReturn()
                          .getResponse()));
      assertThat(responses.get(0).getStatus()).isEqualTo(200);
      assertThat(responses.get(1).getStatus()).isEqualTo(204);
      String result =
          results(responses.get(0).getContentAsString(StandardCharsets.UTF_8)).getFirst();
      assertThat(items()).isEqualTo(result.equals("CREATED") ? 1 : 0);
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"leave", "remove"})
  void 나가기나_내보내기를_기다렸으면_만들지_않고_404다(String how) throws Exception {
    long card = favorite(mine, "수제 엽서", "");
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try (Connection blocker = dataSource.getConnection()) {
      blocker.setAutoCommit(false);
      try {
        LockWaits.run(blocker, "select id from member where id = " + me + " for update");
        Future<MockHttpServletResponse> out = pool.submit(() -> goOut(how));
        LockWaits.await(jdbc, 1);
        Future<MockHttpServletResponse> late =
            pool.submit(() -> add(mine, key, row("a", card, "")).andReturn().getResponse());
        LockWaits.await(jdbc, 2);
        blocker.rollback();
        assertThat(out.get(20, TimeUnit.SECONDS).getStatus()).isEqualTo(204);
        MockHttpServletResponse response = late.get(20, TimeUnit.SECONDS);
        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getContentAsString()).contains("TRIP_NOT_FOUND");
      } finally {
        blocker.rollback();
      }
    } finally {
      pool.shutdownNow();
    }
    assertThat(items()).isZero();
  }

  @Test
  void 입력이_틀리면_400이고_아무것도_만들지_않는다() throws Exception {
    long card = favorite(mine, "수제 엽서", "");
    String tooMany =
        IntStream.rangeClosed(1, 51)
            .mapToObj(i -> row("r" + i, card, ""))
            .collect(Collectors.joining(","));
    for (String rows :
        List.of(
            "",
            "null",
            tooMany,
            row("a", card, "") + "," + row("a", card, ""),
            row("a", card, ",\"quantity\":0"),
            row("a", card, ",\"location\":\"POCKET\""),
            row("a", card, ",\"conditions\":{\"batteryWh\":0}"),
            row("", card, ""),
            "{\"clientRowId\":\"a\"}")) {
      add(mine, key, rows)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }
    add(mine, null, row("a", card, "")).andExpect(status().isBadRequest());
    add(mine, "한번만", row("a", card, "")).andExpect(status().isBadRequest());
    assertThat(items()).isZero();
  }

  @Test
  void 로그인하지_않으면_401_토큰이_없으면_403_멤버가_아니면_404다() throws Exception {
    long card = favorite(mine, "수제 엽서", "");
    add(null, key, row("a", card, "")).andExpect(status().isUnauthorized());
    mvc.perform(
            post("/trips/{t}/items/batch", publicId(trip))
                .cookie(mine)
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"rows\":[" + row("a", card, "") + "]}"))
        .andExpect(status().isForbidden());
    add(Sessions.login(mvc, IDS.incrementAndGet()), key, row("a", card, ""))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
    assertThat(items()).isZero();
  }

  @Test
  @DisplayName("PRD 4장 5번 저장 목록으로 추가한 짐은 반복 추천의 여행 수에 넣지 않는다")
  void 반복_추천에는_세지_않는다() throws Exception {
    long card = favorite(mine, "수제 엽서", "");
    add(mine, key, row("a", card, "")).andExpect(status().isOk());
    assertThat(
            jdbc.queryForObject(
                """
                select count(*) from item where owner_member_id = ?
                  and registration_source in ('DIRECT','SUGGESTED','DEFAULT_DIRECT','PHOTO')
                """,
                Long.class,
                me))
        .isZero();
  }

  private MockHttpServletResponse goOut(String how) throws Exception {
    var request =
        how.equals("leave")
            ? post("/trips/{t}/me/leave", publicId(trip))
                .cookie(mine)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"nextHostMemberId\":null}")
            : delete("/trips/{t}/members/{m}", publicId(trip), me).cookie(theirs);
    return mvc.perform(request.with(csrf())).andReturn().getResponse();
  }

  private static String row(String clientRowId, long favoriteId, String more) {
    return "{\"clientRowId\":\"%s\",\"favoriteId\":%d".formatted(clientRowId, favoriteId)
        + more
        + "}";
  }

  private ResultActions add(Cookie who, String key, String... rows) throws Exception {
    var request =
        post("/trips/{t}/items/batch", publicId(trip))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"rows\":[" + String.join(",", rows) + "]}");
    if (who != null) {
      request.cookie(who);
    }
    return mvc.perform(key == null ? request : request.header("Idempotency-Key", key));
  }

  private long favorite(Cookie who, String name, String more) throws Exception {
    String body =
        content(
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

  private void deleteFavorite(long id) throws Exception {
    mvc.perform(delete("/me/favorite-items/{id}", id).cookie(mine).with(csrf()))
        .andExpect(status().isNoContent());
  }

  private static String content(ResultActions result) throws Exception {
    return result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
  }

  private static List<String> results(String body) {
    return JsonPath.read(body, "$.rows[*].result");
  }

  private Map<String, Object> item(String body, int row) {
    int id = JsonPath.read(body, "$.rows[" + row + "].itemId");
    return jdbc.queryForMap("select *, conditions->>'batteryWh' as wh from item where id = ?", id);
  }

  private long items() {
    return jdbc.queryForObject(
        "select count(*) from item where owner_member_id = ?", Long.class, me);
  }

  private void confirm() {
    jdbc.update("update member set confirmed_at = now() where id = ?", me);
  }

  private boolean confirmed() {
    return jdbc.queryForObject(
        "select confirmed_at is not null from member where id = ?", Boolean.class, me);
  }
}
