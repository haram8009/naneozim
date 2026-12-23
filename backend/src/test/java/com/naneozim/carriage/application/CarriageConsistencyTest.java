package com.naneozim.carriage.application;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.naneozim.item.domain.ItemLocation;
import com.naneozim.reference.application.Catalog;
import com.naneozim.reference.application.CatalogMatch;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import com.naneozim.trip.domain.Route;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

// R08 통합 검수(#656, ai-carriage-sources.md 9장). 실제 사용자 목록 대신 품목 사전 전체로 만든 합성 목록을 쓴다
@IntegrationTest
class CarriageConsistencyTest {

  private static final String SCHEMA = "r08_before";
  private static final AtomicLong KAKAO = new AtomicLong(6_560_000_000L);

  /** 모든 품목에 같이 넣는 조건. 품목이 묻지 않는 값은 판정에 쓰이지 않는다. */
  private static final List<String> CONDITIONS =
      List.of(
          "",
          // 기준의 경계(허용)
          "{\"batteryWh\":100,\"containerMl\":100,\"aerosol\":true,\"toolType\":\"OTHER\",\"toolLengthCm\":10,\"bladeLengthCm\":6}",
          "{\"batteryWh\":160,\"containerMl\":101,\"aerosol\":false,\"toolType\":\"DRIVER\",\"bladeLengthCm\":6.1}",
          "{\"batteryWh\":160.1,\"containerMl\":501,\"aerosol\":true,\"toolType\":\"OTHER\",\"toolLengthCm\":10.1,\"bladeLengthCm\":7}");

  private record Variant(String conditions, int quantity) {}

  /** 3개는 개수 한도(보조배터리 2개, 라이터 1개)를 넘는다. */
  private static final List<Variant> VARIANTS =
      Stream.concat(
              CONDITIONS.stream().map(c -> new Variant(c, 1)),
              Stream.of(new Variant(CONDITIONS.get(1), 3)))
          .toList();

  /** PRD 3-B 표에서 확정을 막는 사유. */
  private static final Set<String> BLOCKING =
      Set.of(
          "PROHIBITED",
          "INVALID_LOCATION",
          "CONDITION_NOT_MET",
          "QUANTITY_EXCEEDED",
          "CONDITION_REQUIRED");

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired DataSource dataSource;
  @Autowired ObjectMapper json;
  @Autowired Catalog catalog;
  @Autowired CarriageRules rules;
  @Autowired CarriageCheck check;
  @Autowired DistributionInputs distribution;

  long trip;
  long user;
  long me;
  Cookie haram;

  void setUp(Route route, String baggage) throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    long kakao = KAKAO.incrementAndGet();
    user = fixtures.user(kakao);
    me = fixtures.member(trip, user, "하람", null);
    haram = Sessions.login(mvc, kakao);
    jdbc.update("update trip set route = ? where id = ?", route.name(), trip);
    if (baggage != null) {
      jdbc.update(
          "insert into member_baggage(member_id, no_flight, cabin_allowance_g, checked_allowance_g,"
              + " bag_weight_g, updated_at) values (?, "
              + baggage
              + ", 0, now())",
          me);
    }
  }

  private static final String FLIES = "false, 99900, 99900";

  // --- 1. R 단계 전후 ---

  @Test
  void R_단계_전보다_느슨해진_판정은_근거가_있는_국내선_액체뿐이다() {
    JdbcTemplate before = before();
    try {
      Set<String> looser = new TreeSet<>();
      int compared = 0;
      Map<String, Long> old = new HashMap<>();
      before.query(
          "select alias, catalog_item_id from catalog_alias",
          rs -> {
            old.put(rs.getString(1), rs.getLong(2));
          });
      var oldRules = before.queryForList("select * from carriage_rule order by route nulls last");
      Map<String, CatalogMatch> now = catalog.matchAll(old.keySet());
      for (Route route : Route.values()) {
        var sets =
            rules.forCatalogItems(
                now.values().stream().map(CatalogMatch::catalogItemId).toList(), route);
        for (String alias : old.keySet()) {
          Long id = now.containsKey(alias) ? now.get(alias).catalogItemId() : null;
          for (long quantity : new long[] {1, 2, 3}) {
            var after = CarriageRules.judge(id, sets.get(id), quantity);
            for (ItemLocation location : ItemLocation.values()) {
              CarriageResult was = legacy(oldRules, old.get(alias), route, location, quantity);
              compared++;
              CarriageResult is = after.get(location).result();
              if (strictness(is) < strictness(was)) {
                looser.add(
                    "%s %s %s %s→%s"
                        .formatted(
                            now.get(alias).name(),
                            route,
                            location,
                            was,
                            strictness(is) == 0 ? "경고 없음" : is));
              }
            }
          }
        }
      }
      assertThat(compared).isGreaterThan(5000);
      assertThat(looser)
          .containsExactlyInAnyOrder(
              "샴푸 DOMESTIC CABIN NEEDS_REVIEW→경고 없음",
              "샴푸 DOMESTIC ON_BODY NEEDS_REVIEW→경고 없음",
              "선크림 DOMESTIC CABIN NEEDS_REVIEW→경고 없음",
              "선크림 DOMESTIC ON_BODY NEEDS_REVIEW→경고 없음");
    } finally {
      jdbc.execute("drop schema if exists " + SCHEMA + " cascade");
    }
  }

  /** R01 직전(ddb241a7의 부모)의 CarriageRules.judge. 품목은 있고 규칙이 없으면 검사 불필요였다. */
  private static CarriageResult legacy(
      List<Map<String, Object>> rules, long id, Route route, ItemLocation location, long quantity) {
    List<Map<String, Object>> all =
        rules.stream()
            .filter(r -> r.get("catalog_item_id").equals(id))
            .filter(r -> r.get("route") == null || r.get("route").equals(route.name()))
            .toList();
    if (all.isEmpty()) {
      return CarriageResult.NOT_REQUIRED;
    }
    return all.stream()
        .filter(r -> r.get("location").equals(location.name()))
        .findFirst()
        .map(
            r -> {
              Integer max = (Integer) r.get("max_quantity");
              if ((Boolean) r.get("volume_dependent")) {
                return CarriageResult.NEEDS_REVIEW;
              }
              return max != null && quantity > max
                  ? CarriageResult.FORBIDDEN
                  : CarriageResult.valueOf((String) r.get("verdict"));
            })
        .orElse(CarriageResult.NEEDS_REVIEW);
  }

  /** 짐을 덜 막는 순서. 검사 불필요와 허용은 둘 다 경고가 없다. */
  private static int strictness(CarriageResult result) {
    return switch (result) {
      case NOT_REQUIRED, ALLOWED -> 0;
      case LIMITED -> 1;
      case NEEDS_REVIEW -> 2;
      case FORBIDDEN -> 3;
    };
  }

  /** 검토 상태(V21)를 넣기 전의 데이터. */
  private JdbcTemplate before() {
    HikariDataSource app = (HikariDataSource) dataSource;
    String url = app.getJdbcUrl();
    DriverManagerDataSource old =
        new DriverManagerDataSource(
            url + (url.contains("?") ? "&" : "?") + "currentSchema=" + SCHEMA,
            app.getUsername(),
            app.getPassword());
    Flyway.configure()
        .dataSource(old)
        .schemas(SCHEMA)
        .locations("classpath:db/migration")
        .target("20")
        .load()
        .migrate();
    return new JdbcTemplate(old);
  }

  // --- 2. 네 곳의 판정 ---

  @ParameterizedTest
  @EnumSource(Route.class)
  void 저장_전_확인과_내_짐과_확정이_모든_품목에_같은_판정을_준다(Route route) throws Exception {
    for (Variant variant : VARIANTS) {
      String conditions = variant.conditions();
      int quantity = variant.quantity();
      for (ItemLocation location : ItemLocation.values()) {
        setUp(route, FLIES);
        packAll(location, conditions, quantity);
        JsonNode mine = read(get("/trips/{t}/me/items", publicId(trip)));
        Map<Long, JsonNode> verdicts = new HashMap<>();
        List<String> rows = new ArrayList<>();
        Map<Long, JsonNode> items = new HashMap<>();
        for (JsonNode row : mine.get("items")) {
          JsonNode item = row.get("item");
          long id = item.get("id").asLong();
          verdicts.put(id, row.get("carriage"));
          items.put(id, item);
          rows.add(row(id, item.get("name").asString(), quantity, location, conditions));
        }
        assertThat(verdicts).hasSizeGreaterThan(100);

        Set<Long> withInputs = new LinkedHashSet<>();
        for (int i = 0; i < rows.size(); i++) {
          // 한 줄씩 보낸다. 고치는 중인 짐을 빼고 다시 더하므로 저장한 목록과 합계가 같다
          JsonNode checked =
              read(body(post("/trips/{t}/item-validations", publicId(trip)), rows.get(i)))
                  .get("rows")
                  .get(0);
          long id = checked.get("clientRowId").asLong();
          if (!checked.get("conditionFields").isEmpty()) {
            withInputs.add(id);
          }
          assertThat(checked.get("carriage"))
              .as(items.get(id).get("name") + " " + location + " " + conditions)
              .isEqualTo(verdicts.get(id));
          assertThat(names(checked.get("findings")))
              .containsExactlyElementsOf(codes(verdicts.get(id).get(location.name())));
        }

        Set<Long> blocked = new LinkedHashSet<>();
        Set<Long> warned = new LinkedHashSet<>();
        verdicts.forEach(
            (id, verdict) -> {
              JsonNode here = verdict.get(location.name());
              String result = here.get("result").asString();
              if (codes(here).stream().anyMatch(BLOCKING::contains)) {
                blocked.add(id);
              } else if (result.equals("LIMITED") && withInputs.contains(id)) {
                assertThat(codes(here)).isEmpty();
              } else if (result.equals("LIMITED") || result.equals("NEEDS_REVIEW")) {
                warned.add(id);
              } else {
                assertThat(result).isIn("ALLOWED", "NOT_REQUIRED");
              }
            });
        assertThat(issueItems(mine.get("confirmBlockers"))).isEqualTo(blocked);
        assertThat(issueItems(mine.get("confirmWarnings"))).isEqualTo(warned);
      }
    }
  }

  @ParameterizedTest
  @EnumSource(Route.class)
  void 단건_확인과_자동_분배도_같은_판정을_쓴다(Route route) throws Exception {
    setUp(route, FLIES);
    jdbc.update("update member set confirmed_at = now() where id = ?", me);
    for (Variant variant : VARIANTS) {
      String conditions = variant.conditions();
      int quantity = variant.quantity();
      jdbc.update("delete from item where trip_id = ?", trip);
      jdbc.update(
          """
          insert into item(trip_id, category, name, quantity, weight_g, weight_estimated, location,
            needs_purchase, checked, version, created_at, updated_at, catalog_item_id, conditions)
          select ?, 'SHARED', name, ?, 1, false, null, false, false, 0, now(), now(), id, ?::jsonb
          from catalog_item
          """,
          trip,
          quantity,
          conditions.isEmpty() ? null : conditions);
      var rows = distribution.read(trip, user).rows();
      assertThat(rows).hasSizeGreaterThan(100);
      for (var row : rows) {
        String name =
            jdbc.queryForObject(
                "select name from catalog_item where id = ?", String.class, row.catalogId());
        JsonNode alone =
            read(body(
                    post("/trips/{t}/item-validations", publicId(trip)),
                    row(null, name, quantity, null, conditions)))
                .get("rows")
                .get(0);
        if (conditions.isEmpty()) {
          JsonNode preview =
              read(get("/trips/{t}/me/carriage-preview", publicId(trip)).param("name", name));
          assertThat(preview.get("carriage")).as(name).isEqualTo(alone.get("carriage"));
        }
        Set<String> allowed = new TreeSet<>(names(alone.get("allowedLocations")));
        allowed.remove("ON_BODY");
        assertThat(row.choices().stream().map(c -> c.location().name()))
            .as(name + " " + conditions)
            .containsExactlyInAnyOrderElementsOf(allowed);
      }
    }
  }

  // --- 3. 저장과 확정 판정표(PRD 3-B) ---

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        // 짐 | 수량 | 위치 | 조건 | 저장 | 확인 없이 확정 | 확인하고 확정 | 까닭
        "칼 | 1 | CHECKED | | 201 | 200 | 200 | ",
        "상의 | 1 | CHECKED | | 201 | 200 | 200 | ",
        "전자담배 | 1 | CABIN | | 201 | 409 | 200 | CARRIAGE_LIMITED",
        "보조배터리 | 1 | CABIN | {\"batteryWh\":50} | 201 | 200 | 200 | ",
        "보조배터리 | 2 | ON_BODY | {\"batteryWh\":100} | 201 | 200 | 200 | ",
        "보조배터리 | 3 | CABIN | {\"batteryWh\":50} | 201 | 409 | 409 | CARRIAGE_FORBIDDEN",
        "보조배터리 | 1 | CABIN | {\"batteryWh\":120} | 201 | 409 | 200 | CARRIAGE_NEEDS_REVIEW",
        "가위 | 1 | CABIN | {\"bladeLengthCm\":6} | 201 | 200 | 200 | ",
        "샴푸 | 1 | CABIN | {\"containerMl\":100} | 201 | 200 | 200 | ",
        "할머니 부적 | 1 | CHECKED | | 201 | 409 | 200 | CARRIAGE_NEEDS_REVIEW",
        "랜턴 | 1 | CHECKED | | 201 | 409 | 200 | CARRIAGE_NEEDS_REVIEW",
        "샴푸 | 1 | CABIN | | 201 | 409 | 409 | CARRIAGE_LIMITED",
        "손소독제 | 1 | CABIN | | 201 | 409 | 409 | CARRIAGE_LIMITED",
        "칼 | 1 | CABIN | | 201 | 409 | 409 | CARRIAGE_FORBIDDEN",
        "가위 | 1 | CABIN | {\"bladeLengthCm\":7} | 201 | 409 | 409 | CARRIAGE_FORBIDDEN",
        "라이터 | 2 | CABIN | | 201 | 409 | 409 | CARRIAGE_FORBIDDEN",
        "부탄가스 | 1 | CHECKED | | 409 | | | ",
        "보조배터리 | 1 | CABIN | {\"batteryWh\":161} | 409 | | | ",
      })
  void 저장과_확정은_판정표대로다(
      String name,
      int quantity,
      ItemLocation location,
      String conditions,
      int save,
      Integer confirm,
      Integer approved,
      String issue)
      throws Exception {
    setUp(Route.INTERNATIONAL, FLIES);
    assertThat(add(name, quantity, location, conditions).getStatus()).isEqualTo(save);
    if (save != 201) {
      return;
    }
    MockHttpServletResponse plain =
        send(post("/trips/{t}/me/confirmation", publicId(trip)).with(csrf()));
    assertThat(plain.getStatus()).isEqualTo(confirm);
    if (issue != null) {
      assertThat(json.readTree(text(plain)).get("latest").get(0).get("type").asString())
          .isEqualTo(issue);
    }
    assertThat(approve()).isEqualTo(approved);
  }

  @Test
  void 확인_필요를_승인해도_다른_차단은_남는다() throws Exception {
    setUp(Route.INTERNATIONAL, FLIES);
    add("할머니 부적", 1, ItemLocation.CHECKED, null);
    add("샴푸", 1, ItemLocation.CABIN, null);
    assertThat(approve()).isEqualTo(409);
    jdbc.update("update item set location = 'CHECKED' where trip_id = ?", trip);
    assertThat(approve()).isEqualTo(200);
  }

  // --- 4. 허용량과 노선 ---

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      nullValues = "없음",
      value = {
        // 허용량 | 금지품 저장 | 판정이 있는지 | 확인하고 확정
        "없음 | 201 | true | 409",
        "true, null, null | 201 | false | 200",
        "false, 7000, 0 | 409 | true | 409",
        "false, 7000, 15000 | 409 | true | 409",
      })
  void 허용량을_모르면_막지_않고_알리며_항공편_없음이면_검사하지_않는다(
      String baggage, int prohibited, boolean judged, int approved) throws Exception {
    setUp(Route.INTERNATIONAL, baggage);
    assertThat(add("부탄가스", 1, ItemLocation.CHECKED, null).getStatus()).isEqualTo(prohibited);
    assertThat(add("칼", 1, ItemLocation.CABIN, null).getStatus()).isEqualTo(201);
    JsonNode mine = read(get("/trips/{t}/me/items", publicId(trip)));
    for (JsonNode row : mine.get("items")) {
      assertThat(row.get("carriage").isNull()).isEqualTo(!judged);
    }
    List<String> blockers =
        StreamSupport.stream(mine.get("confirmBlockers").spliterator(), false)
            .map(i -> i.get("type").asString())
            .toList();
    assertThat(blockers.contains("CARRIAGE_FORBIDDEN")).isEqualTo(judged);
    assertThat(blockers.contains("BAGGAGE_MISSING")).isEqualTo(baggage == null);
    assertThat(approve()).isEqualTo(approved);
  }

  @Test
  void 위탁_허용량이_0이어도_위탁의_반입_판정은_그대로이고_무게_초과로_알린다() throws Exception {
    setUp(Route.INTERNATIONAL, "false, 7000, 0");
    add("칼", 1, ItemLocation.CHECKED, null);
    JsonNode mine = read(get("/trips/{t}/me/items", publicId(trip)));
    assertThat(mine.get("items").get(0).get("carriage").get("CHECKED").get("result").asString())
        .isEqualTo("ALLOWED");
    assertThat(mine.get("confirmWarnings").get(0).get("type").asString()).isEqualTo("OVERWEIGHT");
  }

  @Test
  void 노선을_바꾸면_저장한_짐을_새_노선으로_다시_판정한다() throws Exception {
    setUp(Route.DOMESTIC, FLIES);
    add("샴푸", 1, ItemLocation.CABIN, null);
    assertThat(send(post("/trips/{t}/me/confirmation", publicId(trip)).with(csrf())).getStatus())
        .isEqualTo(200);
    jdbc.update("update trip set route = 'INTERNATIONAL' where id = ?", trip);
    // 확정을 푸는 것은 여행 수정이 한다(EditTripApiTest). 풀지 못해도 확정으로 보이지 않는다
    JsonNode mine = read(get("/trips/{t}/me/items", publicId(trip)));
    assertThat(mine.get("confirmedAt").isNull()).isTrue();
    assertThat(approve()).isEqualTo(409);
  }

  // --- 도구 ---

  private void packAll(ItemLocation location, String conditions, int quantity) {
    jdbc.update(
        """
        insert into item(trip_id, category, name, owner_member_id, quantity, weight_g,
          weight_estimated, location, visible, checked, version, created_at, updated_at,
          catalog_item_id, conditions)
        select ?, 'PERSONAL', name, ?, ?, 1, false, ?, false, false, 0, now(), now(), id, ?::jsonb
        from catalog_item
        """,
        trip,
        me,
        quantity,
        location.name(),
        conditions.isEmpty() ? null : conditions);
  }

  private static String row(
      Long id, String name, int quantity, ItemLocation location, String conditions) {
    return "{\"rows\":[{\"clientRowId\":\"%s\",\"name\":\"%s\",\"quantity\":%d%s%s%s}]}"
        .formatted(
            id == null ? "a" : id,
            name,
            quantity,
            id == null ? "" : ",\"excludeItemId\":" + id,
            location == null ? "" : ",\"location\":\"" + location + "\"",
            conditions.isEmpty() ? "" : ",\"conditions\":" + conditions);
  }

  private MockHttpServletResponse add(
      String name, int quantity, ItemLocation location, String conditions) throws Exception {
    return send(
        body(
            post("/trips/{t}/items", publicId(trip)),
            "{\"category\":\"PERSONAL\",\"name\":\"%s\",\"quantity\":%d,\"weightG\":1,\"location\":\"%s\"%s}"
                .formatted(
                    name,
                    quantity,
                    location,
                    conditions == null ? "" : ",\"conditions\":" + conditions)));
  }

  private int approve() throws Exception {
    String version =
        read(get("/trips/{t}/me/items", publicId(trip))).get("warningVersion").asString();
    return send(body(
            post("/trips/{t}/me/confirmation", publicId(trip)),
            "{\"warningVersion\":\"" + version + "\"}"))
        .getStatus();
  }

  private static List<String> codes(JsonNode verdict) {
    return StreamSupport.stream(verdict.get("reasons").spliterator(), false)
        .map(r -> r.get("code").asString())
        .distinct()
        .toList();
  }

  private static List<String> names(JsonNode array) {
    return StreamSupport.stream(array.spliterator(), false).map(JsonNode::asString).toList();
  }

  /** 짐마다 딱 한 번 나와야 한다. */
  private static Set<Long> issueItems(JsonNode issues) {
    Set<Long> ids = new LinkedHashSet<>();
    for (JsonNode issue : issues) {
      assertThat(ids.add(issue.get("itemId").asLong())).isTrue();
    }
    return ids;
  }

  private static MockHttpServletRequestBuilder body(
      MockHttpServletRequestBuilder request, String content) {
    return request.with(csrf()).contentType(MediaType.APPLICATION_JSON).content(content);
  }

  private JsonNode read(MockHttpServletRequestBuilder request) throws Exception {
    MockHttpServletResponse response = send(request);
    assertThat(response.getStatus()).as(text(response)).isEqualTo(200);
    return json.readTree(text(response));
  }

  private MockHttpServletResponse send(MockHttpServletRequestBuilder request) throws Exception {
    return mvc.perform(request.cookie(haram)).andReturn().getResponse();
  }

  private static String text(MockHttpServletResponse response) {
    return new String(response.getContentAsByteArray(), StandardCharsets.UTF_8);
  }
}
