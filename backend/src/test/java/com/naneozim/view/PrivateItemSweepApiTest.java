package com.naneozim.view;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.springframework.web.util.UriComponentsBuilder;

// 방과 초대의 조회 API를 컨트롤러 목록에서 모두 찾아 부른다(S17, NT18). 새 조회 API도 저절로 검사한다.
// 주소에 새 변수가 생기면 값을 찾지 못해 실패하므로 아래 vars에 더한다
@IntegrationTest
class PrivateItemSweepApiTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(1_000_180_000L);
  private static final String NAME = "비밀일기장XQ";

  /** 비공개 짐에만 있는 값. 비공개 무게는 합계로만 보여 준다(S17). */
  private static final List<String> PRIVATE = List.of(NAME, "\"quantity\":77", "87653");

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  @Autowired
  @Qualifier("requestMappingHandlerMapping")
  RequestMappingHandlerMapping mappings;

  @Test
  @DisplayName("NT18 다른 멤버의 비공개 짐은 어떤 조회 응답에도 이름·수량·물품별 무게가 없다")
  void 모든_조회_응답에_남의_비공개_짐이_없다() throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    long trip = fixtures.trip();
    long kakaoMinji = KAKAO_IDS.incrementAndGet();
    long kakaoJunho = KAKAO_IDS.incrementAndGet();
    long minji = fixtures.member(trip, fixtures.user(kakaoMinji), "민지", null);
    long junho = fixtures.member(trip, fixtures.user(kakaoJunho), "준호", null);
    jdbc.update("update trip set host_member_id = ? where id = ?", junho, trip);
    String token = "sweep-" + trip;
    jdbc.update(
        "insert into invite (trip_id, token, created_at) values (?, ?, now())", trip, token);
    privateItem(trip, minji, NAME, 77, 87_653);
    // 비공개가 하나뿐이면 합계가 곧 그 짐의 무게다
    privateItem(trip, minji, "비공개 양말", 1, 100);
    Cookie owner = Sessions.login(mvc, kakaoMinji);
    Cookie other = Sessions.login(mvc, kakaoJunho);
    long expense = expense(trip, owner, minji, junho);
    Map<String, Object> vars =
        Map.of("tripId", publicId(trip), "memberId", minji, "expenseId", expense, "token", token);

    List<String> paths =
        mappings.getHandlerMethods().keySet().stream()
            .filter(info -> info.getMethodsCondition().getMethods().contains(RequestMethod.GET))
            .flatMap(info -> info.getPatternValues().stream())
            .filter(path -> path.contains("{tripId}") || path.contains("{token}"))
            .sorted()
            .toList();

    assertThat(paths).contains("/trips/{tripId}/expenses", "/trips/{tripId}/expenses/{expenseId}");
    for (String path : paths) {
      MockHttpServletResponse response = read(path, vars, other);
      assertThat(response.getStatus()).as(path).isEqualTo(200);
      assertThat(response.getContentAsString()).as(path).doesNotContain(PRIVATE);
    }
    // 본인에게는 보인다. 표식이 응답에 나오는 모양 그대로인지 함께 본다
    assertThat(read("/trips/{tripId}/me/items", vars, owner).getContentAsString())
        .contains(PRIVATE);
  }

  private void privateItem(long trip, long owner, String name, int quantity, int weightG) {
    jdbc.update(
        """
        insert into item (trip_id, category, name, owner_member_id, quantity, weight_g,
                          weight_estimated, location, visible, checked, version, created_at, updated_at)
        values (?, 'PERSONAL', ?, ?, ?, ?, false, 'CHECKED', false, false, 0, now(), now())
        """,
        trip,
        name,
        owner,
        quantity,
        weightG);
  }

  private long expense(long trip, Cookie as, long payer, long with) throws Exception {
    String json =
        """
        {"title":"저녁","amountWon":30000,"payerMemberId":%d,"shareMemberIds":[%d,%d]}
        """
            .formatted(payer, payer, with);
    String saved =
        mvc.perform(
                post("/trips/{t}/expenses", publicId(trip))
                    .cookie(as)
                    .with(csrf())
                    .header("Idempotency-Key", UUID.randomUUID().toString())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(json))
            .andReturn()
            .getResponse()
            .getContentAsString();
    return JsonPath.<Integer>read(saved, "$.id");
  }

  private MockHttpServletResponse read(String path, Map<String, Object> vars, Cookie as)
      throws Exception {
    return mvc.perform(
            get(UriComponentsBuilder.fromPath(path).buildAndExpand(vars).toUri())
                .cookie(as)
                // carriage-preview의 필수 값. 다른 조회는 쓰지 않는다
                .param("name", "칼"))
        .andReturn()
        .getResponse();
  }
}
