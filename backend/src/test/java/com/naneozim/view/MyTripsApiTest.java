package com.naneozim.view;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// GET /me/trips (메뉴의 내 여행, #425)
@IntegrationTest
class MyTripsApiTest {

  private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Seoul"));

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  TripFixtures fixtures;

  @BeforeEach
  void setUp() {
    fixtures = new TripFixtures(jdbc);
  }

  @Test
  void 내_여행을_출발일이_빠른_순으로_요약해_준다() throws Exception {
    long me = fixtures.user(42501);
    long later = tripFrom(TODAY.plusDays(10));
    long past = tripFrom(TODAY.minusDays(30));
    jdbc.update("update trip set cover_id = 7 where id = ?", later);
    fixtures.member(later, me, "하람", null);
    fixtures.member(past, me, "하람", null);

    myTrips(42501)
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$.trips[*].trip.id")
                .value(contains(TripFixtures.publicId(past), TripFixtures.publicId(later))))
        .andExpect(jsonPath("$.trips[1].trip.destination").value("오사카"))
        .andExpect(jsonPath("$.trips[1].trip.route").value("INTERNATIONAL"))
        .andExpect(jsonPath("$.trips[1].trip.startDate").value(TODAY.plusDays(10).toString()))
        .andExpect(jsonPath("$.trips[1].trip.endDate").value(TODAY.plusDays(13).toString()))
        .andExpect(jsonPath("$.trips[1].trip.coverId").value(7))
        .andExpect(jsonPath("$.trips[1].trip.dDay").value(10));
  }

  @Test
  void 멤버_수는_나간_멤버를_빼고_센다() throws Exception {
    long me = fixtures.user(42502);
    long trip = fixtures.trip();
    fixtures.member(trip, me, "하람", null);
    fixtures.member(trip, fixtures.user(42503), "민지", null);
    fixtures.member(trip, fixtures.user(42504), "준호", null, Instant.now());

    myTrips(42502).andExpect(jsonPath("$.trips[0].memberCount").value(2));
  }

  @Test
  void 방마다_내가_방장인지_준다() throws Exception {
    long me = fixtures.user(42508);
    long hosting = tripFrom(TODAY.plusDays(1));
    long joined = tripFrom(TODAY.plusDays(2));
    long mine = fixtures.member(hosting, me, "하람", null);
    fixtures.member(joined, me, "하람", null);
    long minji = fixtures.member(joined, fixtures.user(42509), "민지", null);
    jdbc.update("update trip set host_member_id = ? where id = ?", mine, hosting);
    jdbc.update("update trip set host_member_id = ? where id = ?", minji, joined);

    myTrips(42508).andExpect(jsonPath("$.trips[*].isHost").value(contains(true, false)));
  }

  @Test
  void 나간_방과_닫힌_방과_남의_방은_없다() throws Exception {
    long me = fixtures.user(42505);
    long mine = fixtures.trip();
    fixtures.member(mine, me, "하람", null);
    fixtures.member(fixtures.trip(), me, "하람", null, Instant.now());
    fixtures.member(fixtures.trip(Instant.now()), me, "하람", null);
    fixtures.member(fixtures.trip(), fixtures.user(42506), "민지", null);

    myTrips(42505)
        .andExpect(jsonPath("$.trips[*].trip.id").value(contains(TripFixtures.publicId(mine))));
  }

  @Test
  void 참여한_방이_없으면_빈_목록이다() throws Exception {
    myTrips(42507).andExpect(status().isOk()).andExpect(jsonPath("$.trips").value(empty()));
  }

  @Test
  void 로그인하지_않으면_401_UNAUTHENTICATED이다() throws Exception {
    mvc.perform(get("/me/trips"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  private long tripFrom(LocalDate start) {
    long id = fixtures.trip();
    jdbc.update(
        "update trip set start_date = ?, end_date = ? where id = ?", start, start.plusDays(3), id);
    return id;
  }

  private ResultActions myTrips(long kakaoUserId) throws Exception {
    return mvc.perform(get("/me/trips").cookie(Sessions.login(mvc, kakaoUserId)));
  }
}
