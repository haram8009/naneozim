package com.naneozim.item;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.Concurrent;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 추가 조건과 무게 출처를 저장하고, 저장할 때 반입을 다시 본다 (api.md 짐, S25 #442)
@IntegrationTest
class ItemConditionApiTest {

  private static final AtomicLong KAKAO = new AtomicLong(4_420_000_000L);
  private static final String TOO_BIG = "{\"batteryWh\":200}";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  long trip;
  long haramId;
  long minjiId;
  Cookie haram;
  Cookie minji;

  @BeforeEach
  void setUp() throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    long kakaoHaram = KAKAO.incrementAndGet();
    long kakaoMinji = KAKAO.incrementAndGet();
    haramId = fixtures.member(trip, fixtures.user(kakaoHaram), "하람", null);
    minjiId = fixtures.member(trip, fixtures.user(kakaoMinji), "민지", null);
    haram = Sessions.login(mvc, kakaoHaram);
    minji = Sessions.login(mvc, kakaoMinji);
  }

  @ParameterizedTest
  @ValueSource(strings = {"PERSONAL", "SHARED", "REQUIRED"})
  void 조건은_보내지_않으면_그대로이고_보내면_통째로_바뀐다(String category) throws Exception {
    fly(haram);
    long id =
        created(
            item(
                category,
                "보조배터리",
                ",\"conditions\":{\"batteryMah\":10000,\"batteryVoltage\":3.7}"));

    edit(id, 0, "\"quantity\":2")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.conditions.batteryMah").value(10000))
        .andExpect(jsonPath("$.conditions.batteryVoltage").value(3.7));
    edit(id, version(id), "\"conditions\":{\"batteryWh\":37.5}")
        .andExpect(jsonPath("$.conditions.batteryWh").value(37.5))
        .andExpect(jsonPath("$.conditions.batteryMah").isEmpty());
    edit(id, version(id), "\"conditions\":{}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.conditions").isEmpty());
  }

  @ParameterizedTest
  @ValueSource(strings = {"PERSONAL", "SHARED", "REQUIRED"})
  void 다른_품목이_되면_조건을_비우고_같은_품목이면_남긴다(String category) throws Exception {
    long id = created(item(category, "보조배터리", ",\"conditions\":{\"batteryWh\":37}"));

    edit(id, 0, "\"name\":\"배터리팩\"").andExpect(jsonPath("$.conditions.batteryWh").value(37));
    edit(id, version(id), "\"name\":\"샴푸\"")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.conditions").isEmpty());
    edit(id, version(id), "\"name\":\"선크림\",\"conditions\":{\"containerMl\":50}")
        .andExpect(jsonPath("$.conditions.containerMl").value(50));
  }

  @Test
  void 필수_짐의_조건은_내_값만_바뀌고_이름을_바꾸면_모두의_조건을_비운다() throws Exception {
    long id = created(item("REQUIRED", "샴푸", ",\"conditions\":{\"containerMl\":90}"));
    assertThat(conditions(id, minjiId)).isNull();
    patchItem(minji, id, "{\"version\":0,\"conditions\":{\"containerMl\":70}}")
        .andExpect(status().isOk());
    assertThat(conditions(id, haramId)).contains("90");

    edit(id, version(id), "\"name\":\"칼\"").andExpect(status().isOk());
    assertThat(conditions(id, haramId)).isNull();
    assertThat(conditions(id, minjiId)).isNull();
  }

  @Test
  void 필수_짐의_이름과_함께_지금과_같은_값을_보내도_저장된다() throws Exception {
    long shampoo =
        created(item("REQUIRED", "샴푸", ",\"weightG\":300,\"conditions\":{\"containerMl\":90}"));
    edit(shampoo, 0, "\"name\":\"선크림\",\"conditions\":{\"containerMl\":90}")
        .andExpect(jsonPath("$.conditions.containerMl").value(90));
    assertThat(conditions(shampoo, haramId)).contains("90");

    long unknown = created(item("REQUIRED", "가상짐", ",\"weightG\":7,\"weightEstimated\":true"));
    edit(unknown, 0, "\"name\":\"가상짐둘\",\"weightG\":7,\"weightEstimated\":true")
        .andExpect(jsonPath("$.weightG").value(7));
    assertThat(source(unknown)).isEqualTo("AI");
  }

  @Test
  void 조건을_바꾸면_확정이_풀리고_같은_값이면_풀리지_않는다() throws Exception {
    long id = created(item("PERSONAL", "샴푸", ",\"conditions\":{\"containerMl\":90}"));
    jdbc.update("update member set confirmed_at = now() where id = ?", haramId);

    edit(id, 0, "\"conditions\":{\"containerMl\":90}").andExpect(status().isOk());
    assertThat(confirmed()).isTrue();
    edit(id, version(id), "\"conditions\":{\"containerMl\":80}").andExpect(status().isOk());
    assertThat(confirmed()).isFalse();
  }

  @Test
  @DisplayName("NT22a 용량을 비운 기내 보조배터리에 50Wh를 입력하면 경고 확인 없이 확정한다")
  void 용량을_모르는_보조배터리는_확정을_막고_입력하면_확정된다() throws Exception {
    fly(haram);
    long id = created(item("PERSONAL", "보조배터리", ",\"weightG\":200,\"location\":\"CABIN\""));
    confirm()
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.latest[0].itemId").value(id));

    edit(id, 0, "\"conditions\":{\"batteryWh\":50}").andExpect(jsonPath("$.findings").isEmpty());
    mvc.perform(get("/trips/{t}/me/items", publicId(trip)).cookie(haram))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].carriage.CABIN.result").value("LIMITED"))
        .andExpect(jsonPath("$.items[0].carriage.CABIN.note").isNotEmpty())
        .andExpect(jsonPath("$.confirmBlockers").isEmpty())
        .andExpect(jsonPath("$.confirmWarnings").isEmpty());
    confirm().andExpect(status().isOk());
  }

  private ResultActions confirm() throws Exception {
    return mvc.perform(
        post("/trips/{t}/me/confirmation", publicId(trip)).cookie(haram).with(csrf()));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"batteryWh\":0}",
        "{\"batteryWh\":-1}",
        "{\"batteryWh\":1.234}",
        "{\"batteryWh\":1e400000000}",
        "{\"batteryVoltage\":1e-400000000}",
        "{\"batteryMah\":1000000}",
        "{\"containerMl\":0}",
        "{\"containerMl\":100001}",
        "{\"toolType\":\"HAMMER\"}",
        "{\"toolLengthCm\":\"길다\"}"
      })
  void 조건의_형식이_틀리면_400이고_저장하지_않는다(String conditions) throws Exception {
    add(haram, null, item("PERSONAL", "공구", ",\"conditions\":" + conditions))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    assertThat(count()).isZero();
  }

  @ParameterizedTest
  @CsvSource({
    "카메라, '', CATALOG, 500, true",
    "카메라, ',\"weightG\":7', USER, 7, false",
    "카메라, ',\"weightG\":7,\"weightEstimated\":true', CATALOG, 500, true",
    "가상짐, ',\"weightG\":7,\"weightEstimated\":true', AI, 7, true",
    "가상짐, '', , , false"
  })
  void 무게는_직접_입력과_품목_사전과_AI_순서로_정하고_출처를_남긴다(
      String name, String weight, String source, Integer grams, boolean estimated)
      throws Exception {
    long id = created(item("PERSONAL", name, weight));
    assertThat(
            jdbc.queryForMap(
                "select weight_source, weight_g, weight_estimated from item where id = ?", id))
        .containsEntry("weight_source", source)
        .containsEntry("weight_g", grams)
        .containsEntry("weight_estimated", estimated);
  }

  @Test
  void 수정한_무게와_이름도_출처를_따라_바꾼다() throws Exception {
    long id = created(item("REQUIRED", "가상짐", ",\"weightG\":7,\"weightEstimated\":true"));
    assertThat(source(id)).isEqualTo("AI");
    edit(id, 0, "\"name\":\"카메라\"").andExpect(jsonPath("$.weightG").value(500));
    assertThat(source(id)).isEqualTo("CATALOG");
    edit(id, version(id), "\"weightG\":450").andExpect(status().isOk());
    assertThat(source(id)).isEqualTo("USER");
    edit(id, version(id), "\"weightG\":9,\"weightEstimated\":true")
        .andExpect(jsonPath("$.weightG").value(500));
    assertThat(source(id)).isEqualTo("CATALOG");
  }

  @ParameterizedTest
  @CsvSource({
    "PERSONAL, 부탄가스, ''",
    "REQUIRED, 부탄가스, ''",
    "SHARED, 부탄가스, ',\"assigneeMemberId\":%d'",
    "PERSONAL, 보조배터리, ',\"conditions\":{\"batteryWh\":200}'"
  })
  @DisplayName("PRD 3-B 모든 위치에서 금지인 짐은 추가할 때 막고 위치별 판정을 준다")
  void 전면_금지인_짐은_추가하지_않는다(String category, String name, String more) throws Exception {
    fly(haram);
    add(haram, null, item(category, name, more.replace("%d", "" + haramId)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CARRIAGE_PROHIBITED"))
        .andExpect(jsonPath("$.latest.CABIN.result").value("FORBIDDEN"))
        .andExpect(jsonPath("$.latest.CHECKED.result").value("FORBIDDEN"))
        .andExpect(jsonPath("$.latest.ON_BODY.sourceUrl").isNotEmpty());
    assertThat(count()).isZero();
  }

  @Test
  void 비행하는지_모르거나_항공편이_없거나_담당자가_없으면_막지_않는다() throws Exception {
    created(item("PERSONAL", "부탄가스", ""));
    fly(haram);
    created(item("SHARED", "부탄가스", ""));
    created(item("SHARED", "부탄가스", ",\"assigneeMemberId\":" + minjiId));
    baggage(minji, "{\"noFlight\":true}");
    add(minji, null, item("PERSONAL", "부탄가스", "")).andExpect(status().isCreated());
  }

  @Test
  void 이미_금지인_짐은_고칠_수_있고_새로_금지가_되는_수정만_막는다() throws Exception {
    long butane = created(item("PERSONAL", "부탄가스", ""));
    long battery = created(item("PERSONAL", "보조배터리", ""));
    long shared = created(item("SHARED", "부탄가스", ""));
    fly(haram);
    fly(minji);

    edit(butane, 0, "\"quantity\":2").andExpect(status().isOk());
    edit(shared, 0, "\"assigneeMemberId\":" + haramId).andExpect(status().isOk());
    int before = version(battery);
    edit(battery, before, "\"quantity\":2,\"conditions\":" + TOO_BIG)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CARRIAGE_PROHIBITED"))
        .andExpect(jsonPath("$.latest.CABIN.reasons[0].code").value("CONDITION_NOT_MET"));
    edit(battery, before, "\"name\":\"부탄가스\"")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.latest.CABIN.reasons[0].code").value("PROHIBITED"));
    assertThat(
            jdbc.queryForMap(
                "select name, quantity, version, conditions from item where id = ?", battery))
        .containsEntry("name", "보조배터리")
        .containsEntry("quantity", 1)
        .containsEntry("version", (long) before)
        .containsEntry("conditions", null);
  }

  @Test
  @DisplayName("NT78 남이 담당한 공용 짐을 고쳐 막혀도 담당자의 다른 짐 수량은 보이지 않는다")
  void 막힌_까닭에_담당자의_수량_합계가_없다() throws Exception {
    fly(minji);
    add(minji, null, item("PERSONAL", "보조배터리", ",\"quantity\":9")).andExpect(status().isCreated());
    long shared = created(item("SHARED", "배터리팩", ",\"assigneeMemberId\":" + minjiId));

    String body =
        edit(shared, 0, "\"conditions\":" + TOO_BIG)
            .andExpect(status().isConflict())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(body)
        .contains("CARRIAGE_PROHIBITED")
        .doesNotContain("QUANTITY_EXCEEDED", "Quantity\":1", "Quantity\":9");
  }

  @Test
  void 버전이_다르면_금지보다_먼저_최신_짐을_준다() throws Exception {
    fly(haram);
    long id = created(item("PERSONAL", "보조배터리", ""));
    edit(id, 7, "\"conditions\":" + TOO_BIG)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("ITEM_VERSION_CONFLICT"))
        .andExpect(jsonPath("$.latest.id").value(id));
  }

  @Test
  void 저장하면_정한_위치의_최신_사유를_주고_남의_짐이면_null이다() throws Exception {
    fly(haram);
    add(haram, null, item("PERSONAL", "보조배터리", ",\"quantity\":3,\"location\":\"CHECKED\""))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.findings[0]").value("INVALID_LOCATION"))
        .andExpect(jsonPath("$.findings[1]").value("QUANTITY_EXCEEDED"));
    // 위치 미정이면 어느 위치에도 남는 사유만
    add(haram, null, item("PERSONAL", "보조배터리", ""))
        .andExpect(jsonPath("$.location").isEmpty())
        .andExpect(jsonPath("$.findings.length()").value(1))
        .andExpect(jsonPath("$.findings[0]").value("QUANTITY_EXCEEDED"));
    add(haram, null, item("PERSONAL", "상의", "")).andExpect(jsonPath("$.findings").isEmpty());
    String others =
        add(haram, null, item("SHARED", "부적", ",\"assigneeMemberId\":" + minjiId))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(others).contains("\"findings\":null");
  }

  @Test
  void 동시에_추가해도_저장_뒤_합계는_모든_짐을_센다() throws Exception {
    fly(haram);
    List<Callable<Integer>> adds =
        List.of("보조배터리", "배터리팩", "보조배터리").stream()
            .<Callable<Integer>>map(
                n ->
                    () ->
                        add(haram, null, item("PERSONAL", n, ",\"location\":\"CABIN\""))
                            .andReturn()
                            .getResponse()
                            .getStatus())
            .toList();
    assertThat(Concurrent.atOnce(adds)).containsOnly(201);
    mvc.perform(get("/trips/{t}/me/items", publicId(trip)).cookie(haram))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].carriage.CABIN.reasons[0].code").value("QUANTITY_EXCEEDED"))
        .andExpect(jsonPath("$.items[0].carriage.CABIN.reasons[0].totalQuantity").value(3));
  }

  @Test
  void 같은_짐의_조건을_동시에_고치면_한_번만_저장된다() throws Exception {
    long id = created(item("SHARED", "샴푸", ""));
    List<Integer> statuses =
        Concurrent.atOnce(
            List.of(
                () -> conditionStatus(haram, id, 80),
                () -> conditionStatus(minji, id, 90),
                () -> conditionStatus(haram, id, 100)));
    assertThat(statuses).containsExactlyInAnyOrder(200, 409, 409);
    assertThat(version(id)).isOne();
  }

  @Test
  void 필수_짐의_이름_변경과_다른_멤버의_조건_저장이_겹쳐도_옛_품목의_조건이_남지_않는다() throws Exception {
    for (int i = 0; i < 10; i++) {
      long id = created(item("REQUIRED", "샴푸", ""));
      List<Integer> statuses =
          Concurrent.atOnce(
              List.of(
                  () -> edit(id, 0, "\"name\":\"가위\"").andReturn().getResponse().getStatus(),
                  () -> conditionStatus(minji, id, 90)));
      assertThat(statuses.get(0)).isEqualTo(200);
      assertThat(statuses.get(1)).isIn(200, 409);
      assertThat(conditions(id, minjiId)).isNull();
    }
  }

  private int conditionStatus(Cookie who, long id, int ml) throws Exception {
    return patchItem(who, id, "{\"version\":0,\"conditions\":{\"containerMl\":" + ml + "}}")
        .andReturn()
        .getResponse()
        .getStatus();
  }

  @Test
  void 다른_멤버의_짐_목록에는_조건이_없다() throws Exception {
    created(item("PERSONAL", "샴푸", ",\"visible\":true,\"conditions\":{\"containerMl\":90}"));
    String body =
        mvc.perform(get("/trips/{t}/members/{m}/items", publicId(trip), haramId).cookie(minji))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(body).contains("샴푸").doesNotContain("conditions", "containerMl");
  }

  private static String item(String category, String name, String more) {
    return "{\"category\":\"%s\",\"name\":\"%s\"".formatted(category, name) + more + "}";
  }

  private long created(String body) throws Exception {
    String json =
        add(haram, null, body)
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return ((Number) JsonPath.read(json, "$.id")).longValue();
  }

  private ResultActions add(Cookie who, String key, String body) throws Exception {
    var request =
        post("/trips/{t}/items", publicId(trip))
            .cookie(who)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body);
    return mvc.perform(key == null ? request : request.header("Idempotency-Key", key));
  }

  private ResultActions edit(long id, int version, String fields) throws Exception {
    return patchItem(haram, id, "{\"version\":" + version + "," + fields + "}");
  }

  private ResultActions patchItem(Cookie who, long id, String body) throws Exception {
    return mvc.perform(
        patch("/trips/{t}/items/{i}", publicId(trip), id)
            .cookie(who)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private void fly(Cookie who) throws Exception {
    baggage(who, "{\"noFlight\":false,\"cabinAllowanceG\":7000,\"checkedAllowanceG\":15000}");
  }

  private void baggage(Cookie who, String body) throws Exception {
    mvc.perform(
            put("/trips/{t}/me/baggage", publicId(trip))
                .cookie(who)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isOk());
  }

  private int version(long id) {
    return jdbc.queryForObject("select version from item where id = ?", Integer.class, id);
  }

  private long count() {
    return jdbc.queryForObject("select count(*) from item where trip_id = ?", Long.class, trip);
  }

  private String source(long id) {
    return jdbc.queryForObject(
        "select weight_source from required_item_state where item_id = ? and member_id = ?",
        String.class,
        id,
        haramId);
  }

  private String conditions(long id, long member) {
    return jdbc.queryForObject(
        "select conditions::text from required_item_state where item_id = ? and member_id = ?",
        String.class,
        id,
        member);
  }

  private boolean confirmed() {
    return jdbc.queryForObject(
        "select confirmed_at is not null from member where id = ?", Boolean.class, haramId);
  }
}
