package com.naneozim.expense;

import static com.naneozim.expense.ExpenseCreateApiTest.body;
import static com.naneozim.support.TripFixtures.publicId;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.expense.application.ExpenseQuery;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 지출 목록·상세 (api.md 경비·정산, S11, S12, NT74). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class ExpenseReadApiTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired ExpenseQuery query;

  TripFixtures fixtures;
  long trip;
  long haram;
  long minji;
  long kakaoHaram;
  long kakaoMinji;

  @BeforeEach
  void setUp() {
    fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    kakaoHaram = 70_000 + trip * 10 + 1;
    kakaoMinji = kakaoHaram + 1;
    haram = fixtures.member(trip, fixtures.user(kakaoHaram), "하람", null);
    minji = fixtures.member(trip, fixtures.user(kakaoMinji), "민지", null);
    jdbc.update("update trip set host_member_id = ? where id = ?", haram, trip);
  }

  @Test
  void 목록은_최근_것부터이고_나눌_사람_수를_준다() throws Exception {
    create(kakaoHaram, UUID.randomUUID(), body("택시", 12_000, haram, haram));
    create(kakaoMinji, UUID.randomUUID(), body("저녁", 40_000, minji, haram, minji));

    list(kakaoMinji)
        .andExpect(jsonPath("$.items.length()").value(2))
        .andExpect(jsonPath("$.items[0].title").value("저녁"))
        .andExpect(jsonPath("$.items[0].shareCount").value(2))
        .andExpect(jsonPath("$.items[0].registeredByMemberId").value(minji))
        .andExpect(jsonPath("$.items[1].title").value("택시"))
        .andExpect(jsonPath("$.items[1].payerMemberId").value(haram))
        .andExpect(jsonPath("$.tripAmountWon").value(52_000))
        .andExpect(jsonPath("$.settlement.transfers.length()").value(1));
  }

  @Test
  void 지출_상세는_등록자와_방장만_canEdit이다() throws Exception {
    long id = idOf(create(kakaoMinji, UUID.randomUUID(), body("저녁", 30_000, minji, haram, minji)));
    long kakaoJunho = kakaoHaram + 2;
    fixtures.member(trip, fixtures.user(kakaoJunho), "준호", null);

    detail(kakaoMinji, id)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.title").value("저녁"))
        .andExpect(jsonPath("$.canEdit").value(true));
    detail(kakaoHaram, id).andExpect(jsonPath("$.canEdit").value(true));
    detail(kakaoJunho, id)
        .andExpect(jsonPath("$.canEdit").value(false))
        .andExpect(jsonPath("$.shareMemberIds.length()").value(2));
  }

  @Test
  void 다른_방의_지출이나_없는_지출은_404이고_비멤버는_방이_없는_것과_같다() throws Exception {
    long other = fixtures.trip();
    long kakaoOther = kakaoHaram + 3;
    long me = fixtures.member(other, fixtures.user(kakaoOther), "남", null);
    long othersExpense =
        idOf(
            mvc.perform(
                post("/trips/{t}/expenses", publicId(other))
                    .cookie(Sessions.login(mvc, kakaoOther))
                    .with(csrf())
                    .header("Idempotency-Key", UUID.randomUUID().toString())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body("저녁", 1_000, me, me))));

    detail(kakaoHaram, othersExpense)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("EXPENSE_NOT_FOUND"));
    detail(kakaoHaram, 987_654_321L).andExpect(jsonPath("$.code").value("EXPENSE_NOT_FOUND"));
    list(kakaoOther)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
    mvc.perform(get("/trips/{t}/expenses", publicId(trip))).andExpect(status().isUnauthorized());
    mvc.perform(get("/trips/{t}/expenses/{id}", publicId(trip), othersExpense))
        .andExpect(status().isUnauthorized());
  }

  @Test
  @DisplayName("NT74 지출을 등록한 뒤 참여한 멤버는 나눌 사람에 들어가지 않는다")
  void 나중에_참여한_멤버는_나눌_사람에_자동으로_들어가지_않는다() throws Exception {
    long id = idOf(create(kakaoHaram, UUID.randomUUID(), body("숙소", 90_000, haram, haram, minji)));
    long kakaoJunho = kakaoHaram + 2;
    fixtures.member(trip, fixtures.user(kakaoJunho), "준호", null);

    detail(kakaoJunho, id).andExpect(jsonPath("$.shareMemberIds.length()").value(2));
  }

  private ResultActions create(long kakaoUserId, UUID key, String body) throws Exception {
    return mvc.perform(
        post("/trips/{t}/expenses", publicId(trip))
            .cookie(Sessions.login(mvc, kakaoUserId))
            .with(csrf())
            .header("Idempotency-Key", key.toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private ResultActions list(long kakaoUserId) throws Exception {
    return mvc.perform(
        get("/trips/{t}/expenses", publicId(trip)).cookie(Sessions.login(mvc, kakaoUserId)));
  }

  private ResultActions detail(long kakaoUserId, long id) throws Exception {
    return mvc.perform(
        get("/trips/{t}/expenses/{id}", publicId(trip), id)
            .cookie(Sessions.login(mvc, kakaoUserId)));
  }

  private long idOf(ResultActions result) throws Exception {
    return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id"))
        .longValue();
  }
}
