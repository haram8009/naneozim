package com.naneozim.onboarding;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.Concurrent;
import com.naneozim.support.FakeResponsesClient;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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

// 참여와 처음 개인 짐 고르기(api.md 처음 짐 고르기 POST /invites/{token}/join 바뀜, GET·POST
// /trips/{t}/me/initial-items, S5·S17, NT101~NT103, 작업표 T11). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class InitialItemsApiTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(1_000_111_000);
  private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Seoul"));
  private static final LocalDate JUNE = LocalDate.of(TODAY.getYear() + 1, 6, 10);
  private static final String DESTINATION = "참여섬";
  private static final String HOT_BEACH =
      "{\"known\":true,\"destinationTags\":[],\"monthTags\":[\"HOT\",\"RAINY\",\"STRONG_SUN\",\"MOSQUITO\",\"WATER\"]}";
  private static final String NOT_CHOOSABLE = "고를 수 없는 짐이 있어요. 다시 불러와 주세요.";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired FakeResponsesClient fake;

  @BeforeEach
  void setUp() {
    fake.reset();
    jdbc.update(
        "delete from destination_profile where source = 'GENERATED' and destination_key = ?",
        DESTINATION);
  }

  @Test
  @DisplayName("NT101 민지가 추천 수영복·샌들을 더하고 상의를 빼서 설정하면 그 짐만 비공개·체크 안 됨으로 생기고 하람에게는 무게 합계만 보인다")
  void 고른_개인_짐만_비공개로_만든다() throws Exception {
    Cookie haram = login();
    long tripId = recommendedTrip(haram);
    Cookie minji = login();
    long minjiId = join(minji, tripId, "민지");

    List<Map<String, Object>> lines = pendingItems(minji, tripId);
    assertThat(lines).allSatisfy(line -> assertThat(line.get("category")).isEqualTo("PERSONAL"));
    List<String> recommended = names(lines, true);
    List<String> defaults = names(lines, false);
    assertThat(recommended).contains("수영복", "샌들");
    assertThat(defaults).hasSize(11).contains("상의");
    // 추천 짐, 기본 짐 순서
    assertThat(lines.subList(0, recommended.size()))
        .allSatisfy(line -> assertThat(line.get("recommended")).isEqualTo(true));

    List<Long> chosen = new ArrayList<>();
    for (Map<String, Object> line : lines) {
      String name = (String) line.get("name");
      boolean pick =
          (Boolean) line.get("recommended")
              ? name.equals("수영복") || name.equals("샌들")
              : !name.equals("상의");
      if (pick) {
        chosen.add(((Number) line.get("catalogItemId")).longValue());
      }
    }
    choose(minji, tripId, chosen).andExpect(status().isNoContent());
    assertThat(
            jdbc.queryForList(
                "select distinct registration_source from item where owner_member_id=?",
                String.class,
                minjiId))
        .containsExactlyInAnyOrder("SUGGESTED", "DEFAULT_AUTO");

    List<Map<String, Object>> items =
        jdbc.queryForList(
            "select name, location, visible, checked, weight_g * quantity as weight from item"
                + " where category = 'PERSONAL' and owner_member_id = ?",
            minjiId);
    assertThat(items).hasSize(12);
    assertThat(items)
        .filteredOn(row -> List.of("수영복", "샌들", "양말").contains(row.get("name")))
        .hasSize(3)
        .allSatisfy(row -> assertThat(row.get("location")).isEqualTo("CHECKED"));
    assertThat(items.stream().map(row -> (String) row.get("name")))
        .contains("수영복", "샌들")
        .doesNotContain("상의");
    assertThat(items)
        .allSatisfy(
            row -> {
              assertThat(row.get("visible")).isEqualTo(false);
              assertThat(row.get("checked")).isEqualTo(false);
            });
    assertThat(
            jdbc.queryForObject(
                "select initial_items_chosen_at is not null from member where id = ?",
                Boolean.class,
                minjiId))
        .isTrue();

    // S17 하람에게는 무게 합계만: 홈과 민지의 짐 응답 어디에도 이름이 없다
    String home = body(mvc.perform(get("/trips/{t}", publicId(tripId)).cookie(haram)));
    String minjiItems =
        body(
            mvc.perform(
                get("/trips/{t}/members/{m}/items", publicId(tripId), minjiId).cookie(haram)));
    for (Map<String, Object> row : items) {
      assertThat(home).doesNotContain((String) row.get("name"));
      assertThat(minjiItems).doesNotContain((String) row.get("name"));
    }
    int weight = items.stream().mapToInt(row -> (Integer) row.get("weight")).sum();
    assertThat(((Number) JsonPath.read(minjiItems, "$.privateWeightG")).intValue())
        .isEqualTo(weight);
    assertThat(fake.calls()).as("참여와 개인 짐 고르기는 AI를 부르지 않는다").hasSize(1);
  }

  @Test
  @DisplayName("참여하면 필수 짐 값 행만 생기고 개인 짐은 없이 고를 차례가 된다")
  void 참여하면_필수_짐_값만_만든다() throws Exception {
    long tripId = recommendedTrip(login());
    long minjiId = join(login(), tripId, "민지");

    assertThat(personalItems(minjiId)).isZero();
    assertThat(
            jdbc.queryForObject(
                "select count(*) from required_item_state where member_id = ?",
                Integer.class,
                minjiId))
        .isPositive()
        .isEqualTo(
            jdbc.queryForObject(
                "select count(*) from item where trip_id = ? and category = 'REQUIRED'",
                Integer.class,
                tripId));
    assertThat(
            jdbc.queryForObject(
                "select initial_items_chosen_at is null from member where id = ?",
                Boolean.class,
                minjiId))
        .isTrue();
  }

  @Test
  @DisplayName("NT102 고르지 않으면 개인 짐 0개이고 계속 pending이다 / 고른 뒤에는 pending이 아니고 고를 짐이 없다")
  void 고르기_전에는_pending이고_고른_뒤에는_아니다() throws Exception {
    Cookie haram = login();
    long tripId = recommendedTrip(haram);
    Cookie junho = login();
    long junhoId = join(junho, tripId, "준호");

    pendingItems(junho, tripId);
    // 시트를 닫고 홈에 있다가 내 짐을 열어도 그대로다
    mvc.perform(get("/trips/{t}", publicId(tripId)).cookie(junho)).andExpect(status().isOk());
    assertThat(personalItems(junhoId)).isZero();
    pendingItems(junho, tripId);

    choose(junho, tripId, List.of()).andExpect(status().isNoContent());

    initialItems(junho, tripId)
        .andExpect(jsonPath("$.pending").value(false))
        .andExpect(jsonPath("$.items").isEmpty());
    assertThat(personalItems(junhoId)).as("빈 배열이면 개인 짐 없이 골랐다").isZero();
    // 방장(처음 짐을 골라 만든 방)도 같은 차례다
    pendingItems(haram, tripId);
  }

  @Test
  @DisplayName("NT103 추천 없이 기본 짐으로 만든 방에서는 기본 짐만 고르고 AI를 다시 부르지 않는다")
  void 추천_없는_방은_기본_짐만_고른다() throws Exception {
    Cookie haram = login();
    // 제안이 실패해 기본 짐으로 만든 방(SKIPPED)과 옛 방 만들기(추천 상태 없음)
    fake.failWith(com.naneozim.recommendation.infra.ModelFailure.TIMEOUT);
    suggest(haram, DESTINATION);
    long skipped = createTrip(haram, defaultSharedAndRequired(haram));
    long old = createTrip(login(), null);
    int calls = fake.calls().size();

    for (long tripId : new long[] {skipped, old}) {
      Cookie seoyeon = login();
      join(seoyeon, tripId, "서연");
      List<Map<String, Object>> lines = pendingItems(seoyeon, tripId);
      assertThat(lines)
          .isNotEmpty()
          .allSatisfy(line -> assertThat(line.get("recommended")).isEqualTo(false));
      // 추천 짐은 고를 수 없다
      choose(seoyeon, tripId, List.of(catalogId("수영복")))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
          .andExpect(jsonPath("$.message").value(NOT_CHOOSABLE));
    }
    assertThat(fake.calls()).hasSize(calls);
  }

  @Test
  void 옛_방_만들기의_방장은_이미_개인_짐을_골랐다() throws Exception {
    Cookie haram = login();
    long tripId = createTrip(haram, null);

    initialItems(haram, tripId)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.pending").value(false))
        .andExpect(jsonPath("$.items").isEmpty());
  }

  @Test
  @DisplayName("같은 선택을 두 번 동시에 보내도 개인 짐은 한 벌만 생긴다")
  void 두_번_동시에_보내도_한_번만_만든다() throws Exception {
    long tripId = recommendedTrip(login());
    Cookie minji = login();
    long minjiId = join(minji, tripId, "민지");
    List<Long> all = ids(pendingItems(minji, tripId));

    List<Callable<Integer>> requests = new ArrayList<>();
    for (int i = 0; i < 2; i++) {
      requests.add(() -> choose(minji, tripId, all).andReturn().getResponse().getStatus());
    }
    assertThat(Concurrent.atOnce(requests)).containsOnly(204);

    assertThat(personalItems(minjiId)).isEqualTo(all.size());
  }

  @Test
  @DisplayName("이미 골랐으면 다시 보내도 아무것도 바꾸지 않고 204다")
  void 이미_골랐으면_바꾸지_않는다() throws Exception {
    long tripId = recommendedTrip(login());
    Cookie minji = login();
    long minjiId = join(minji, tripId, "민지");
    List<Long> all = ids(pendingItems(minji, tripId));
    choose(minji, tripId, all.subList(0, 2)).andExpect(status().isNoContent());
    Object chosenAt =
        jdbc.queryForObject(
            "select initial_items_chosen_at from member where id = ?", Object.class, minjiId);

    choose(minji, tripId, all).andExpect(status().isNoContent());

    assertThat(personalItems(minjiId)).isEqualTo(2);
    assertThat(
            jdbc.queryForObject(
                "select initial_items_chosen_at from member where id = ?", Object.class, minjiId))
        .isEqualTo(chosenAt);
  }

  @Test
  @DisplayName("고를 짐 목록 밖의 품목이나 같은 품목 두 번은 400이고 아무것도 만들지 않는다")
  void 목록_밖의_품목은_거부한다() throws Exception {
    long tripId = recommendedTrip(login());
    Cookie minji = login();
    long minjiId = join(minji, tripId, "민지");
    long underwear = catalogId("속옷");

    for (List<Long> ids :
        List.of(
            List.of(catalogId("멀티탭")), // 공용 짐
            List.of(catalogId("여권")), // 필수 짐
            List.of(underwear, 999_999_999L))) {
      choose(minji, tripId, ids)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
          .andExpect(jsonPath("$.message").value(NOT_CHOOSABLE));
    }
    choose(minji, tripId, List.of(underwear, underwear))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    choose(minji, tripId, java.util.stream.LongStream.rangeClosed(1, 51).boxed().toList())
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    send(minji, tripId, "{}").andExpect(status().isBadRequest());
    send(minji, tripId, "{\"catalogItemIds\":[null]}").andExpect(status().isBadRequest());

    assertThat(personalItems(minjiId)).isZero();
    pendingItems(minji, tripId);
  }

  @Test
  @DisplayName("멤버가 아니거나 나간 멤버, 없는 방은 404다")
  void 멤버가_아니면_404다() throws Exception {
    long tripId = recommendedTrip(login());
    Cookie stranger = login();
    Cookie minji = login();
    long minjiId = join(minji, tripId, "민지");
    jdbc.update("update member set left_at = now() where id = ?", minjiId);

    for (Cookie person : new Cookie[] {stranger, minji}) {
      initialItems(person, tripId)
          .andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
      choose(person, tripId, List.of())
          .andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
    }
    initialItems(stranger, 999_999_999L).andExpect(status().isNotFound());
    assertThat(
            jdbc.queryForObject(
                "select initial_items_chosen_at is null from member where id = ?",
                Boolean.class,
                minjiId))
        .isTrue();
  }

  @Test
  void 로그인하지_않으면_401이다() throws Exception {
    long tripId = recommendedTrip(login());

    mvc.perform(get("/trips/{t}/me/initial-items", publicId(tripId)))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    send(null, tripId, "{\"catalogItemIds\":[]}")
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  private Cookie login() throws Exception {
    return Sessions.login(mvc, KAKAO_IDS.incrementAndGet());
  }

  @Test
  void 여행명만_바꾸면_추천이_남고_여행지를_바꿨다_되돌려도_다시_추천하지_않는다() throws Exception {
    Cookie host = login();
    long tripId = recommendedTrip(host);
    mvc.perform(get("/trips/{t}", publicId(tripId)).cookie(host))
        .andExpect(jsonPath("$.trip.tripName").value("여름 휴가"))
        .andExpect(jsonPath("$.trip.destination").value(DESTINATION));
    rename(host, tripId, DESTINATION);
    mvc.perform(get("/trips/{t}", publicId(tripId)).cookie(host))
        .andExpect(jsonPath("$.trip.tripName").value("친구들"));
    mvc.perform(get("/me/trips").cookie(host))
        .andExpect(jsonPath("$.trips[0].trip.tripName").value("친구들"));
    assertThat(names(pendingItems(host, tripId), true)).contains("수영복");
    choose(host, tripId, List.of(catalogId("수영복"))).andExpect(status().isNoContent());

    rename(host, tripId, "도쿄");
    rename(host, tripId, DESTINATION);
    initialItems(host, tripId).andExpect(jsonPath("$.pending").value(false));
    assertThat(
            jdbc.queryForList(
                "select name from item where trip_id=? and category='PERSONAL'",
                String.class,
                tripId))
        .containsExactly("수영복");
    Cookie member = login();
    join(member, tripId, "민지");
    assertThat(names(pendingItems(member, tripId), true)).isEmpty();
    assertThat(fake.calls()).hasSize(1);
  }

  private void rename(Cookie host, long tripId, String destination) throws Exception {
    mvc.perform(
            put("/trips/{t}", publicId(tripId))
                .cookie(host)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"tripName":"친구들","destination":"%s","route":"INTERNATIONAL","startDate":"%s","endDate":"%s"}
                    """
                        .formatted(destination, JUNE, JUNE.plusDays(3))))
        .andExpect(status().isNoContent());
  }

  /** 하람이 참여섬에서 추천(READY)을 받아 공용·필수 기본 짐을 골라 만든 방. */
  private long recommendedTrip(Cookie haram) throws Exception {
    fake.respondWith(HOT_BEACH);
    suggest(haram, DESTINATION);
    return createTrip(haram, defaultSharedAndRequired(haram));
  }

  private List<Long> defaultSharedAndRequired(Cookie session) throws Exception {
    return ids(
        suggest(session, DESTINATION).stream()
            .filter(line -> !(Boolean) line.get("recommended"))
            .toList());
  }

  private List<Map<String, Object>> suggest(Cookie session, String destination) throws Exception {
    String response =
        body(
            mvc.perform(
                    post("/packing-suggestions")
                        .cookie(session)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                            """
                            {"destination":"%s","route":"INTERNATIONAL","startDate":"%s","endDate":"%s"}
                            """
                                .formatted(destination, JUNE, JUNE.plusDays(3))))
                .andExpect(status().isOk()));
    return JsonPath.read(response, "$.items");
  }

  /** catalogItemIds가 null이면 옛 방 만들기(기본 목록 전부). */
  private long createTrip(Cookie session, List<Long> catalogItemIds) throws Exception {
    String initial =
        catalogItemIds == null
            ? ""
            : ",\"initialItems\":{\"catalogItemIds\":%s}".formatted(catalogItemIds);
    String response =
        body(
            mvc.perform(
                    post("/trips")
                        .cookie(session)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                            """
                            {"tripName":" 여름 휴가 ","destination":"%s","route":"INTERNATIONAL","startDate":"%s","endDate":"%s","hostName":"하람"%s}
                            """
                                .formatted(DESTINATION, JUNE, JUNE.plusDays(3), initial)))
                .andExpect(status().isCreated()));
    return TripFixtures.adopt(jdbc, JsonPath.read(response, "$.tripId"));
  }

  private long join(Cookie session, long tripId, String name) throws Exception {
    String token =
        jdbc.queryForObject("select token from invite where trip_id = ?", String.class, tripId);
    String response =
        body(
            mvc.perform(
                    post("/invites/{token}/join", token)
                        .cookie(session)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"%s\"}".formatted(name)))
                .andExpect(status().isCreated()));
    return ((Number) JsonPath.read(response, "$.memberId")).longValue();
  }

  private ResultActions initialItems(Cookie session, long tripId) throws Exception {
    return mvc.perform(get("/trips/{t}/me/initial-items", publicId(tripId)).cookie(session));
  }

  /** pending이 true인지 보고 고를 짐을 준다. */
  private List<Map<String, Object>> pendingItems(Cookie session, long tripId) throws Exception {
    String response =
        body(
            initialItems(session, tripId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pending").value(true)));
    return JsonPath.read(response, "$.items");
  }

  @Test
  void 처음_직접_체크한_기본_짐은_선택한_품목에_있어야_한다() throws Exception {
    Cookie session = login();
    long trip = recommendedTrip(session);
    long id = catalogId("상의");
    send(session, trip, "{\"catalogItemIds\":[],\"manuallySelectedCatalogItemIds\":[" + id + "]}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    send(
            session,
            trip,
            "{\"catalogItemIds\":[" + id + "],\"manuallySelectedCatalogItemIds\":[" + id + "]}")
        .andExpect(status().isNoContent());
    assertThat(
            jdbc.queryForObject(
                "select registration_source from item where trip_id=? and category='PERSONAL'",
                String.class,
                trip))
        .isEqualTo("DEFAULT_DIRECT");
  }

  private ResultActions choose(Cookie session, long tripId, List<Long> catalogItemIds)
      throws Exception {
    return send(session, tripId, "{\"catalogItemIds\":%s}".formatted(catalogItemIds));
  }

  /** session이 null이면 로그인하지 않고 보낸다. */
  private ResultActions send(Cookie session, long tripId, String json) throws Exception {
    var request =
        post("/trips/{t}/me/initial-items", publicId(tripId))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(json);
    return mvc.perform(session == null ? request : request.cookie(session));
  }

  private static String body(ResultActions result) throws Exception {
    return result.andReturn().getResponse().getContentAsString();
  }

  private static List<String> names(List<Map<String, Object>> lines, boolean recommended) {
    return lines.stream()
        .filter(line -> line.get("recommended").equals(recommended))
        .map(line -> (String) line.get("name"))
        .toList();
  }

  private static List<Long> ids(List<Map<String, Object>> lines) {
    return lines.stream().map(line -> ((Number) line.get("catalogItemId")).longValue()).toList();
  }

  private long catalogId(String name) {
    return jdbc.queryForObject("select id from catalog_item where name = ?", Long.class, name);
  }

  private int personalItems(long memberId) {
    return jdbc.queryForObject(
        "select count(*) from item where category = 'PERSONAL' and owner_member_id = ?",
        Integer.class,
        memberId);
  }
}
