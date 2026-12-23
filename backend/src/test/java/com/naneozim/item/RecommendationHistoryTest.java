package com.naneozim.item;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.time.InstantSource;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** P5 (#462) 같은 계정의 반복 등록 추천과 여행 종료 추천을 함께 확인한다. */
@IntegrationTest
@TestPropertySource(properties = "packing.favorites.launch=2020-01-01")
class RecommendationHistoryTest {
  private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate db;
  @MockitoBean InstantSource clock;
  private Cookie session;

  @Test
  void 모의_여행은_실제_여행의_추천_횟수에_포함되지_않고_노출과_완료_기록도_남지_않는다() throws Exception {
    LocalDate demoEnd = LocalDate.of(2026, 12, 23);
    when(clock.instant()).thenReturn(demoEnd.atStartOfDay(SEOUL).toInstant());
    TripFixtures fixtures = new TripFixtures(db);
    long user = fixtures.user(462000001L);
    session = Sessions.login(mvc, 462000001L);
    Room first = register(user, "REAL", demoEnd.minusDays(2));
    Room second = register(user, "REAL", demoEnd.minusDays(1));
    Room demo = register(user, "DEMO", demoEnd);
    show(second).andExpect(jsonPath("$.items").isEmpty());
    show(demo).andExpect(jsonPath("$.items").isEmpty());
    reviewCandidates(first).andExpect(jsonPath("$.items[0].tripCount").value(2));

    LocalDate thirdEnd = demoEnd.plusDays(1);
    when(clock.instant()).thenReturn(thirdEnd.atStartOfDay(SEOUL).toInstant());
    reviewCandidates(demo)
        .andExpect(jsonPath("$.pending").value(false))
        .andExpect(jsonPath("$.manualAvailable").value(false))
        .andExpect(jsonPath("$.items").isEmpty());
    skip(demo)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    assertThat(reviewed(demo)).isFalse();
    assertThat(exposures(demo)).isZero();

    Room third = register(user, "REAL", thirdEnd);
    show(demo).andExpect(jsonPath("$.items").isEmpty());
    show(third)
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].tripCount").value(3));
    show(third).andExpect(jsonPath("$.items").isEmpty());
    assertThat(exposures(demo)).isZero();
    assertThat(exposures(third)).isOne();

    when(clock.instant()).thenReturn(thirdEnd.plusDays(1).atStartOfDay(SEOUL).toInstant());
    reviewCandidates(third)
        .andExpect(jsonPath("$.pending").value(true))
        .andExpect(jsonPath("$.items[0].tripCount").value(3));
    skip(third).andExpect(status().isNoContent());
    reviewCandidates(third).andExpect(jsonPath("$.pending").value(false));
    assertThat(reviewed(demo)).isFalse();
    assertThat(reviewed(third)).isTrue();
  }

  private record Room(String path, long member) {}

  private Room register(long user, String cohort, LocalDate end) throws Exception {
    TripFixtures fixtures = new TripFixtures(db);
    long trip = fixtures.trip();
    db.update(
        "update trip set beta_cohort=?, start_date=?, end_date=? where id=?",
        cohort,
        end,
        end,
        trip);
    long member = fixtures.member(trip, user, "민지", null);
    db.update(
        "update member set joined_at=? where id=?",
        end.atStartOfDay(SEOUL).toOffsetDateTime(),
        member);
    String path = "/trips/" + publicId(trip);
    mvc.perform(
            post(path + "/items")
                .cookie(session)
                .with(csrf())
                .contentType("application/json")
                .content("{\"category\":\"PERSONAL\",\"name\":\"여행용 목베개\",\"quantity\":1}"))
        .andExpect(status().isCreated());
    return new Room(path + "/me/", member);
  }

  private ResultActions show(Room room) throws Exception {
    return mvc.perform(
            post(room.path() + "item-recommendations")
                .cookie(session)
                .with(csrf())
                .contentType("application/json")
                .content("{\"rows\":[]}"))
        .andExpect(status().isOk());
  }

  private ResultActions reviewCandidates(Room room) throws Exception {
    return mvc.perform(get(room.path() + "favorite-candidates").cookie(session))
        .andExpect(status().isOk());
  }

  private ResultActions skip(Room room) throws Exception {
    return mvc.perform(
        post(room.path() + "favorite-review")
            .cookie(session)
            .with(csrf())
            .contentType("application/json")
            .content("{\"action\":\"SKIP\",\"rows\":[]}"));
  }

  private int exposures(Room room) {
    return db.queryForObject(
        "select count(*) from item_recommendation where member_id=?", Integer.class, room.member());
  }

  private boolean reviewed(Room room) {
    return db.queryForObject(
        "select favorite_reviewed from member where id=?", Boolean.class, room.member());
  }
}
