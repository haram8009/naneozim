package com.naneozim.carriage;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.OpenApiContract;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.skyscreamer.jsonassert.JSONAssert;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

// 저장 전 짐 확인 (api.md item-validations, S25 #442)
@IntegrationTest
class ItemValidationApiTest {

  private static final AtomicLong KAKAO = new AtomicLong(4_422_000_000L);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  long trip;
  Cookie haram;
  Cookie minji;

  @BeforeEach
  void setUp() throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    long kakaoHaram = KAKAO.incrementAndGet();
    long kakaoMinji = KAKAO.incrementAndGet();
    fixtures.member(trip, fixtures.user(kakaoHaram), "하람", null);
    fixtures.member(trip, fixtures.user(kakaoMinji), "민지", null);
    haram = Sessions.login(mvc, kakaoHaram);
    minji = Sessions.login(mvc, kakaoMinji);
    baggage("{\"noFlight\":false,\"cabinAllowanceG\":7000,\"checkedAllowanceG\":15000}");
  }

  @Test
  void 물을_조건과_실을_수_있는_위치를_준다() throws Exception {
    validate(row("a", "보조배터리", 1, ""), row("b", "공구", 1, ""), row("c", "상의", 1, ""))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rows[*].clientRowId", contains("a", "b", "c")))
        .andExpect(jsonPath("$.rows[0].savable").value(true))
        .andExpect(jsonPath("$.rows[0].conditionFields", contains("BATTERY_WH")))
        .andExpect(jsonPath("$.rows[0].requiredFields", contains("BATTERY_WH")))
        .andExpect(jsonPath("$.rows[0].allowedLocations", empty()))
        .andExpect(jsonPath("$.rows[0].ruleVersion").value(1))
        .andExpect(jsonPath("$.rows[1].conditionFields", contains("TOOL_TYPE")))
        .andExpect(jsonPath("$.rows[1].allowedLocations", contains("CHECKED")))
        .andExpect(jsonPath("$.rows[2].conditionFields", empty()))
        .andExpect(jsonPath("$.rows[2].findings", empty()));
    validate(
            row("a", "보조배터리", 1, ",\"conditions\":{\"batteryWh\":37}"),
            row("b", "공구", 1, ",\"conditions\":{\"toolType\":\"DRIVER\"}"),
            row("c", "보조배터리", 1, ",\"conditions\":{\"batteryWh\":200}"),
            row("d", "요가매트", 1, ""))
        .andExpect(jsonPath("$.rows[0].allowedLocations", contains("CABIN", "ON_BODY")))
        .andExpect(jsonPath("$.rows[0].requiredFields", empty()))
        .andExpect(jsonPath("$.rows[1].conditionFields", contains("TOOL_TYPE", "BLADE_LENGTH_CM")))
        .andExpect(jsonPath("$.rows[1].requiredFields", contains("BLADE_LENGTH_CM")))
        .andExpect(jsonPath("$.rows[2].savable").value(false))
        .andExpect(jsonPath("$.rows[2].allowedLocations", empty()))
        .andExpect(jsonPath("$.rows[3].savable").value(true))
        .andExpect(jsonPath("$.rows[3].findings", contains("UNMATCHED")))
        .andExpect(jsonPath("$.rows[3].ruleVersion").isEmpty());
    assertThat(jdbc.queryForObject("select count(*) from item where trip_id = ?", Long.class, trip))
        .isZero();
  }

  @Test
  @DisplayName("NT68 줄마다 저장할 때 쓰는 기본 위치를 준다. 고른 품목이 이름보다 앞서고 항공편이 없어도 준다")
  void 줄마다_기본_위치를_준다() throws Exception {
    long wallet = jdbc.queryForObject("select id from catalog_item where name = '지갑'", Long.class);
    String[] rows = {
      row("a", "지갑", 1, ""),
      row("b", "상의", 1, ""),
      row("c", "보조배터리", 1, ""),
      row("d", "내 소중한 것", 1, ",\"catalogItemId\":" + wallet),
      row("e", "요가매트", 1, "")
    };
    validate(rows)
        .andExpect(
            jsonPath(
                "$.rows[*].defaultLocation",
                contains("ON_BODY", "CHECKED", null, "ON_BODY", "CHECKED")));

    baggage("{\"noFlight\":false,\"cabinAllowanceG\":7000,\"checkedAllowanceG\":0}");
    validate(rows)
        .andExpect(
            jsonPath(
                "$.rows[*].defaultLocation",
                contains("ON_BODY", "CABIN", null, "ON_BODY", "CABIN")));

    baggage("{\"noFlight\":true}");
    validate(rows)
        .andExpect(
            jsonPath(
                "$.rows[*].defaultLocation",
                contains("ON_BODY", "CHECKED", null, "ON_BODY", "CHECKED")));
  }

  @Test
  void 랜턴은_손전등으로_보지_않고_확인_필요다() throws Exception {
    validate(row("a", "랜턴", 1, ""), row("b", "손전등", 1, ""))
        .andExpect(jsonPath("$.rows[0].findings", contains("UNMATCHED")))
        .andExpect(jsonPath("$.rows[0].carriage.CABIN.result").value("NEEDS_REVIEW"))
        .andExpect(jsonPath("$.rows[0].carriage.CHECKED.result").value("NEEDS_REVIEW"))
        .andExpect(jsonPath("$.rows[0].carriage.ON_BODY.result").value("NEEDS_REVIEW"))
        .andExpect(jsonPath("$.rows[1].findings", empty()));
  }

  @Test
  void 응답은_명세의_예시와_같다() throws Exception {
    String example =
        OpenApiContract.example(
            "POST", "/trips/{tripId}/item-validations", 200, "sprayMissingVolume");
    String body =
        body(
            validate(
                row("a", "선크림", 1, ",\"location\":\"CHECKED\",\"conditions\":{\"aerosol\":true}")));
    JSONAssert.assertEquals(withoutRuleTexts(example), withoutRuleTexts(body), true);
  }

  @Test
  @DisplayName("NT29 같은 요청의 다른 줄과 내 짐을 합치고 고치는 중인 짐의 옛 값은 뺀다")
  void 스프레이_용량을_품목이_달라도_합친다() throws Exception {
    long saved = add(haram, spray("PERSONAL", "선크림", 2, 500));
    add(minji, spray("PERSONAL", "선크림", 9, 500));

    validate(sprayRow("a", "데오드란트", 1, 500, ""), sprayRow("b", "선크림", 1, 500, ""))
        .andExpect(jsonPath("$.rows[0].findings", empty()))
        .andExpect(jsonPath("$.rows[1].findings", empty()));
    validate(sprayRow("a", "데오드란트", 1, 500, ""), sprayRow("b", "선크림", 2, 500, ""))
        .andExpect(jsonPath("$.rows[0].findings", contains("QUANTITY_EXCEEDED")))
        .andExpect(jsonPath("$.rows[0].carriage.CHECKED.reasons[0].totalMl").value(2500))
        .andExpect(jsonPath("$.rows[0].carriage.CHECKED.reasons[0].maxMl").value(2000))
        .andExpect(jsonPath("$.rows[0].carriage.CHECKED.reasons[0].totalQuantity").isEmpty())
        .andExpect(jsonPath("$.rows[0].savable").value(true))
        .andExpect(jsonPath("$.rows[1].findings", contains("QUANTITY_EXCEEDED")));
    validate(sprayRow("a", "선크림", 4, 500, ",\"excludeItemId\":" + saved))
        .andExpect(jsonPath("$.rows[0].findings", empty()));
    // 용량을 모르는 줄은 합계에서 빠지고 스스로 확인 필요다
    validate(
            sprayRow("a", "선크림", 2, 500, ""),
            row("b", "선크림", 9, ",\"location\":\"CHECKED\",\"conditions\":{\"aerosol\":true}"))
        .andExpect(jsonPath("$.rows[0].findings", empty()))
        .andExpect(jsonPath("$.rows[1].findings", contains("CONDITION_REQUIRED")));
  }

  @Test
  @DisplayName("#657 국내선도 스프레이라고 답하면 용량을 묻고 500ml를 넘으면 저장하지 않는다")
  void 국내선_스프레이도_용량을_본다() throws Exception {
    jdbc.update("update trip set route = 'DOMESTIC' where id = ?", trip);
    validate(
            row("a", "선크림", 9, ""),
            row("b", "선크림", 1, ",\"conditions\":{\"aerosol\":true}"),
            sprayRow("c", "데오드란트", 1, 500, ""),
            sprayRow("d", "데오드란트", 1, 501, ""))
        .andExpect(jsonPath("$.rows[0].findings", empty()))
        .andExpect(jsonPath("$.rows[0].requiredFields", empty()))
        .andExpect(jsonPath("$.rows[0].allowedLocations.length()").value(3))
        .andExpect(jsonPath("$.rows[0].ruleVersion").value(2))
        .andExpect(jsonPath("$.rows[1].findings", contains("CONDITION_REQUIRED")))
        .andExpect(jsonPath("$.rows[1].requiredFields", contains("CONTAINER_ML")))
        .andExpect(jsonPath("$.rows[2].findings", empty()))
        .andExpect(jsonPath("$.rows[3].findings", contains("CONDITION_NOT_MET")))
        .andExpect(jsonPath("$.rows[3].savable").value(false));
    add(haram, spray("PERSONAL", "선크림", 1, 500));
    mvc.perform(
            post("/trips/{t}/items", publicId(trip))
                .cookie(haram)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(spray("PERSONAL", "선크림", 1, 501)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CARRIAGE_PROHIBITED"));
  }

  @Test
  void 손소독제_합계는_기내와_몸에_지닌_것만_센다() throws Exception {
    String more = ",\"location\":\"%s\",\"conditions\":{\"containerMl\":100}";
    validate(
            row("a", "손소독제", 3, more.formatted("CABIN")),
            row("b", "손소독제", 2, more.formatted("ON_BODY")),
            row("c", "손소독제", 9, more.formatted("CHECKED")))
        .andExpect(jsonPath("$.rows[0].findings", contains("OUT_OF_SCOPE")))
        .andExpect(jsonPath("$.rows[2].findings", contains("OUT_OF_SCOPE")));
    validate(
            row("a", "손소독제", 3, more.formatted("CABIN")),
            row("b", "손소독제", 3, more.formatted("ON_BODY")))
        .andExpect(jsonPath("$.rows[0].findings", contains("QUANTITY_EXCEEDED", "OUT_OF_SCOPE")))
        .andExpect(jsonPath("$.rows[0].carriage.CABIN.reasons[0].totalMl").value(600));
  }

  @Test
  void 항공편_없음이면_검사하지_않고_허용량이_없으면_막지_않는다() throws Exception {
    validate(row("a", "부탄가스", 1, "")).andExpect(jsonPath("$.rows[0].savable").value(false));
    baggage("{\"noFlight\":true}");
    validate(row("a", "부탄가스", 1, ""))
        .andExpect(jsonPath("$.rows[0].savable").value(true))
        .andExpect(jsonPath("$.rows[0].carriage").isEmpty())
        .andExpect(jsonPath("$.rows[0].ruleVersion").isEmpty())
        .andExpect(jsonPath("$.rows[0].allowedLocations.length()").value(3));
    validateAs(minji, trip, "{\"rows\":[" + row("a", "부탄가스", 1, "") + "]}")
        .andExpect(jsonPath("$.rows[0].savable").value(true))
        .andExpect(jsonPath("$.rows[0].findings", contains("PROHIBITED")));
  }

  @Test
  void 이미_금지인_짐을_고치는_중이면_저장할_수_있다고_준다() throws Exception {
    baggage("{\"noFlight\":true}");
    long butane = add(haram, "{\"category\":\"PERSONAL\",\"name\":\"부탄가스\"}");
    long shampoo = add(haram, "{\"category\":\"PERSONAL\",\"name\":\"샴푸\"}");
    long hers = add(minji, "{\"category\":\"PERSONAL\",\"name\":\"부탄가스\"}");
    long shared = add(minji, "{\"category\":\"SHARED\",\"name\":\"부탄가스\"}");
    baggage("{\"noFlight\":false,\"cabinAllowanceG\":7000,\"checkedAllowanceG\":15000}");
    validate(
            row("a", "부탄가스", 2, ",\"excludeItemId\":" + butane),
            row("b", "부탄가스", 2, ",\"excludeItemId\":" + shampoo),
            row("c", "부탄가스", 2, ",\"excludeItemId\":" + hers),
            row("d", "부탄가스", 2, ",\"excludeItemId\":" + shared))
        .andExpect(jsonPath("$.rows[*].savable", contains(true, false, false, true)));
  }

  @Test
  @Transactional
  void 규칙_버전이_오르면_새_버전을_준다() throws Exception {
    jdbc.update(
        """
        update carriage_review set rule_version = 3 where route = 'INTERNATIONAL'
          and catalog_item_id = (select id from catalog_item where name = '가위')
        """);
    validate(row("a", "가위", 1, "")).andExpect(jsonPath("$.rows[0].ruleVersion").value(3));
  }

  @Test
  void 고른_품목이_이름보다_앞선다() throws Exception {
    long shampoo = jdbc.queryForObject("select id from catalog_item where name = '샴푸'", Long.class);
    validate(row("a", "무실리콘", 1, ",\"catalogItemId\":" + shampoo))
        .andExpect(jsonPath("$.rows[0].conditionFields", contains("CONTAINER_ML")));
    validate(row("a", "무실리콘", 1, ",\"catalogItemId\":999999999"))
        .andExpect(status().isBadRequest());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{}",
        "{\"rows\":[]}",
        "{\"rows\":[null]}",
        "{\"rows\":[{\"clientRowId\":\"a\",\"name\":\" \",\"quantity\":1}]}",
        "{\"rows\":[{\"clientRowId\":\"a\",\"name\":\"스물한글자를넘기는아주아주아주긴짐이름이에요\",\"quantity\":1}]}",
        "{\"rows\":[{\"clientRowId\":\"a\",\"name\":\"가\\u0000위\",\"quantity\":1}]}",
        "{\"rows\":[{\"clientRowId\":\"a\",\"name\":\"가위\",\"quantity\":0}]}",
        "{\"rows\":[{\"clientRowId\":\"a\",\"name\":\"가위\"}]}",
        "{\"rows\":[{\"clientRowId\":\"\",\"name\":\"가위\",\"quantity\":1}]}",
        "{\"rows\":[{\"clientRowId\":\"a\",\"name\":\"가위\",\"quantity\":1,\"conditions\":{\"bladeLengthCm\":0}}]}",
        "{\"rows\":[{\"clientRowId\":\"a\",\"name\":\"가위\",\"quantity\":1},"
            + "{\"clientRowId\":\"a\",\"name\":\"칼\",\"quantity\":1}]}"
      })
  void 형식이_틀리면_400이다(String body) throws Exception {
    validateAs(haram, trip, body)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
  }

  @Test
  void 스무_줄까지만_받고_로그인과_멤버를_확인한다() throws Exception {
    validateAs(haram, trip, rows(20)).andExpect(status().isOk());
    validateAs(haram, trip, rows(21)).andExpect(status().isBadRequest());
    long other = new TripFixtures(jdbc).trip();
    validateAs(haram, other, rows(1))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
    mvc.perform(
            post("/trips/{t}/item-validations", publicId(trip))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(rows(1)))
        .andExpect(status().isUnauthorized());
  }

  private static String rows(int count) {
    return IntStream.range(0, count)
        .mapToObj(i -> row("r" + i, "상의", 1, ""))
        .collect(Collectors.joining(",", "{\"rows\":[", "]}"));
  }

  private static String row(String id, String name, int quantity, String more) {
    return "{\"clientRowId\":\"%s\",\"name\":\"%s\",\"quantity\":%d".formatted(id, name, quantity)
        + more
        + "}";
  }

  private static String sprayRow(String id, String name, int quantity, int ml, String more) {
    return row(id, name, quantity, sprayFields(ml) + more);
  }

  private static String spray(String category, String name, int quantity, int ml) {
    return "{\"category\":\"%s\",\"name\":\"%s\",\"quantity\":%d"
            .formatted(category, name, quantity)
        + sprayFields(ml)
        + "}";
  }

  private static String sprayFields(int ml) {
    return ",\"location\":\"CHECKED\",\"conditions\":{\"aerosol\":true,\"containerMl\":" + ml + "}";
  }

  private long add(Cookie who, String body) throws Exception {
    return ((Number)
            JsonPath.read(
                body(
                    mvc.perform(
                            post("/trips/{t}/items", publicId(trip))
                                .cookie(who)
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                        .andExpect(status().isCreated())),
                "$.id"))
        .longValue();
  }

  private static String body(ResultActions result) throws Exception {
    return result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
  }

  private static String withoutRuleTexts(String json) {
    return json.replaceAll(
        "\"(note|sourceUrl|effectiveDate)\"\\s*:\\s*\"[^\"]*\"", "\"$1\":\"있음\"");
  }

  private ResultActions validate(String... rows) throws Exception {
    return validateAs(haram, trip, "{\"rows\":[" + String.join(",", rows) + "]}");
  }

  private ResultActions validateAs(Cookie who, long tripId, String body) throws Exception {
    return mvc.perform(
        post("/trips/{t}/item-validations", publicId(tripId))
            .cookie(who)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private void baggage(String body) throws Exception {
    mvc.perform(
            put("/trips/{t}/me/baggage", publicId(trip))
                .cookie(haram)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isOk());
  }
}
