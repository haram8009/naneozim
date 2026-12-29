package com.naneozim.carriage;

import static com.naneozim.support.TripFixtures.publicId;
import static org.hamcrest.Matchers.hasKey;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.skyscreamer.jsonassert.JSONAssert;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.transaction.annotation.Transactional;

// 반입 검사 미리보기 (api.md 수하물·확정·반입 검사 carriage-preview, S10, SP3). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class CarriagePreviewApiTest {

  // 이 작업의 카카오 ID 범위(1_400_000_000~). 여행 ID로 만들지 않는다
  private static final AtomicLong KAKAO = new AtomicLong(1_400_000_000L);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  long trip;
  long memberId;
  Cookie haram;
  Cookie minjiSession;

  @BeforeEach
  void setUp() throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    long kakaoHaram = KAKAO.incrementAndGet();
    long kakaoMinji = KAKAO.incrementAndGet();
    memberId = fixtures.member(trip, fixtures.user(kakaoHaram), "하람", null);
    fixtures.member(trip, fixtures.user(kakaoMinji), "민지", null);
    haram = Sessions.login(mvc, kakaoHaram);
    minjiSession = Sessions.login(mvc, kakaoMinji);
  }

  @Test
  @DisplayName("NT26 보조배터리 위탁은 금지, 3개면 기내도 금지이고 판정에 출처와 기준일이 있다")
  void 예시_짐을_규칙대로_판정한다() throws Exception {
    preview("보조배터리", 1, null)
        .andExpect(jsonPath("$.carriage.CHECKED.result").value("FORBIDDEN"))
        .andExpect(jsonPath("$.carriage.CHECKED.sourceUrl").isNotEmpty())
        .andExpect(jsonPath("$.carriage.CHECKED.effectiveDate").isNotEmpty())
        .andExpect(jsonPath("$.carriage.CABIN.result").value("NEEDS_REVIEW"));
    preview("보조배터리", 3, null).andExpect(jsonPath("$.carriage.CABIN.result").value("FORBIDDEN"));
  }

  @Test
  @DisplayName("NT28 규칙에 없는 짐은 '통과' 대신 확인 필요, 검토로 제외한 품목은 검사 불필요")
  void 규칙에_없는_짐은_확인_필요다() throws Exception {
    preview("요가매트", 1, null)
        .andExpect(jsonPath("$.catalogMatched").value(false))
        .andExpect(jsonPath("$.estimatedWeightG").isEmpty())
        .andExpect(jsonPath("$.restricted").value(false))
        .andExpect(jsonPath("$.carriage.CABIN.result").value("NEEDS_REVIEW"))
        .andExpect(jsonPath("$.carriage.CHECKED.result").value("NEEDS_REVIEW"))
        .andExpect(jsonPath("$.carriage.ON_BODY.result").value("NEEDS_REVIEW"));
    preview("상의", 1, null)
        .andExpect(jsonPath("$.catalogMatched").value(true))
        .andExpect(jsonPath("$.restricted").value(false))
        .andExpect(jsonPath("$.carriage.CHECKED.result").value("NOT_REQUIRED"));
  }

  @Test
  @DisplayName("NT29 별칭이 다른 보조배터리는 내 짐과 수량을 합치고, 고치는 중인 짐은 뺀다")
  void 별칭이_달라도_수량을_합친다() throws Exception {
    long two = create("배터리팩", 2, "ON_BODY");

    preview("보조 배터리", 1, null)
        .andExpect(jsonPath("$.catalogMatched").value(true))
        .andExpect(jsonPath("$.estimatedWeightG").value(200))
        .andExpect(jsonPath("$.restricted").value(true))
        .andExpect(jsonPath("$.carriage.CABIN.result").value("FORBIDDEN"));
    preview("보조배터리", 1, two).andExpect(jsonPath("$.carriage.CABIN.result").value("NEEDS_REVIEW"));
  }

  @Test
  @DisplayName("NT29 내가 맡은 공용 짐도 수량에 합치고, 그 짐을 고칠 때는 뺀다")
  void 고치는_중인_공용_짐은_수량에서_뺀다() throws Exception {
    create("배터리팩", 1, "ON_BODY");
    long shared =
        create(
            "{\"category\":\"SHARED\",\"name\":\"보조배터리\",\"assigneeMemberId\":%d}"
                .formatted(memberId));

    preview("보조배터리", 1, null)
        .andExpect(jsonPath("$.carriage.CABIN.result").value("FORBIDDEN"))
        .andExpect(jsonPath("$.carriage.CABIN.reasons[0].totalQuantity").value(3));
    preview("보조배터리", 1, shared)
        .andExpect(jsonPath("$.carriage.CABIN.result").value("NEEDS_REVIEW"));
  }

  @Test
  @DisplayName("NT68 저장할 때 쓰는 기본 위치를 미리 준다. 지갑은 허용량과 상관없이 몸에 지님, 위험 품목은 비운다")
  void 저장할_때의_기본_위치를_미리_준다() throws Exception {
    preview("지갑", 1, null).andExpect(jsonPath("$.defaultLocation").value("ON_BODY"));
    preview("상의", 1, null).andExpect(jsonPath("$.defaultLocation").value("CHECKED"));
    preview("요가매트", 1, null).andExpect(jsonPath("$.defaultLocation").value("CHECKED"));
    preview("보조배터리", 1, null)
        .andExpect(jsonPath("$").value(hasKey("defaultLocation")))
        .andExpect(jsonPath("$.defaultLocation").isEmpty());

    baggage("{\"noFlight\":false,\"cabinAllowanceG\":7000,\"checkedAllowanceG\":0}");
    preview("지갑", 1, null).andExpect(jsonPath("$.defaultLocation").value("ON_BODY"));
    preview("상의", 1, null).andExpect(jsonPath("$.defaultLocation").value("CABIN"));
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

  @Test
  void 수량이_1보다_작으면_1로_센다() throws Exception {
    create("배터리팩", 2, "ON_BODY");

    preview("보조배터리", -1, null).andExpect(jsonPath("$.carriage.CABIN.result").value("FORBIDDEN"));
  }

  @Test
  void 항공편_없음이면_검사하지_않는다() throws Exception {
    mvc.perform(
            put("/trips/{t}/me/baggage", publicId(trip))
                .cookie(haram)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"noFlight\":true}"))
        .andExpect(status().isOk());

    preview("보조배터리", 1, null)
        .andExpect(jsonPath("$.restricted").value(true))
        .andExpect(jsonPath("$.carriage").isEmpty());
  }

  @Test
  void 미리보기는_멤버가_아니면_404_로그인이_없으면_401이다() throws Exception {
    long other = new TripFixtures(jdbc).trip();
    mvc.perform(
            get("/trips/{t}/me/carriage-preview", publicId(other))
                .param("name", "칼")
                .cookie(minjiSession))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
    mvc.perform(get("/trips/{t}/me/carriage-preview", publicId(trip)).param("name", "칼"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void 이름이_없거나_비었거나_수량이_숫자가_아니면_400이다() throws Exception {
    mvc.perform(get("/trips/{t}/me/carriage-preview", publicId(trip)).cookie(haram))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    mvc.perform(
            get("/trips/{t}/me/carriage-preview", publicId(trip)).cookie(haram).param("name", " "))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    mvc.perform(
            get("/trips/{t}/me/carriage-preview", publicId(trip))
                .cookie(haram)
                .param("name", "칼")
                .param("quantity", "많이"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
  }

  @Test
  @DisplayName("명세의 200 예시와 실제 응답은 사유 순서와 근거의 유무까지 같다")
  void 정상_응답은_명세의_예시와_같다() throws Exception {
    preview("보조배터리", 3, null).andExpect(sameAsExample("quantityExceeded"));
    preview("샴푸", 1, null).andExpect(sameAsExample("conditionRequired"));
    preview("요가매트", 1, null).andExpect(sameAsExample("unmatched"));
  }

  @Test
  void 세_위치가_모두_금지된_품목은_위치_오류와_구분한다() throws Exception {
    preview("부탄가스", 1, null)
        .andExpect(jsonPath("$.carriage.CABIN.reasons[0].code").value("PROHIBITED"))
        .andExpect(jsonPath("$.carriage.CHECKED.reasons[0].code").value("PROHIBITED"))
        .andExpect(jsonPath("$.carriage.ON_BODY.reasons[0].code").value("PROHIBITED"));
  }

  @Test
  @Transactional
  void 검토하지_않은_위탁_규칙은_미리보기와_내_짐에서_같은_경고를_준다() throws Exception {
    jdbc.update("update carriage_review set status = 'UNREVIEWED' where route = 'INTERNATIONAL'");
    jdbc.update("update carriage_rule set scope = 'UNKNOWN' where location = 'CHECKED'");
    create("샴푸", 1, "CHECKED");
    preview("샴푸", 1, null)
        .andExpect(jsonPath("$.carriage.CHECKED.result").value("NEEDS_REVIEW"))
        .andExpect(jsonPath("$.carriage.CHECKED.reasons[0].code").value("UNREVIEWED"))
        .andExpect(jsonPath("$.carriage.CHECKED.reasons[1].code").value("OUT_OF_SCOPE"));
    mvc.perform(get("/trips/{t}/me/items", publicId(trip)).cookie(haram))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].carriage.CHECKED.reasons[0].code").value("UNREVIEWED"))
        .andExpect(jsonPath("$.items[0].carriage.CHECKED.reasons[1].code").value("OUT_OF_SCOPE"))
        .andExpect(jsonPath("$.confirmWarnings[0].type").value("CARRIAGE_NEEDS_REVIEW"));
  }

  private static ResultMatcher sameAsExample(String name) {
    return result ->
        JSONAssert.assertEquals(
            withoutRuleTexts(example(200, name)),
            withoutRuleTexts(result.getResponse().getContentAsString(StandardCharsets.UTF_8)),
            true);
  }

  // 문구·출처·기준일은 규칙을 다시 확인할 때마다 바뀌는 데이터라 있는지만 본다
  private static String withoutRuleTexts(String json) {
    return json.replaceAll(
        "\"(note|sourceUrl|effectiveDate)\"\\s*:\\s*\"[^\"]*\"", "\"$1\":\"있음\"");
  }

  @Test
  void 오류_응답은_명세의_예시와_같다() throws Exception {
    mvc.perform(
            get("/trips/{t}/me/carriage-preview", publicId(trip)).cookie(haram).param("name", " "))
        .andExpect(content().json(example(400, "invalidInput"), JsonCompareMode.STRICT));
    mvc.perform(get("/trips/{t}/me/carriage-preview", publicId(trip)).param("name", "칼"))
        .andExpect(content().json(example(401, "unauthenticated"), JsonCompareMode.STRICT));
    mvc.perform(
            get("/trips/{t}/me/carriage-preview", publicId(new TripFixtures(jdbc).trip()))
                .cookie(haram)
                .param("name", "칼"))
        .andExpect(content().json(example(404, "tripNotFound"), JsonCompareMode.STRICT));
  }

  private static String example(int status, String name) {
    return OpenApiContract.example("GET", "/trips/{tripId}/me/carriage-preview", status, name);
  }

  private long create(String name, int quantity, String location) throws Exception {
    return create(
        "{\"category\":\"PERSONAL\",\"name\":\"%s\",\"quantity\":%d,\"location\":\"%s\"}"
            .formatted(name, quantity, location));
  }

  private long create(String item) throws Exception {
    String body =
        mvc.perform(
                post("/trips/{t}/items", publicId(trip))
                    .cookie(haram)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(item))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return ((Number) JsonPath.read(body, "$.id")).longValue();
  }

  private ResultActions preview(String name, int quantity, Long excludeItemId) throws Exception {
    var request =
        get("/trips/{t}/me/carriage-preview", publicId(trip))
            .cookie(haram)
            .param("name", name)
            .param("quantity", String.valueOf(quantity));
    if (excludeItemId != null) {
      request.param("excludeItemId", String.valueOf(excludeItemId));
    }
    return mvc.perform(request);
  }
}
