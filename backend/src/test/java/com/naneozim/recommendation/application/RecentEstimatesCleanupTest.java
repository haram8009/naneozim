package com.naneozim.recommendation.application;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.member.application.AiPreferences;
import com.naneozim.recommendation.application.RecentEstimates.Key;
import com.naneozim.reference.application.Catalog;
import com.naneozim.support.FakeKakaoClient;
import com.naneozim.support.FakeResponsesClient;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 최근 결과를 서버 메모리에서 지우는 때(docs/plan/withdrawal.md 1장)
@IntegrationTest
class RecentEstimatesCleanupTest {

  private static final AtomicLong KAKAO = new AtomicLong(2_439_700_000L);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired FakeResponsesClient fake;
  @Autowired FakeKakaoClient kakao;
  @Autowired AiPreferences preferences;
  @Autowired Catalog catalog;
  @Autowired RecentEstimates recent;
  @Autowired ScheduledTaskHolder scheduled;

  TripFixtures fixtures;
  long trip;
  String answer;

  record Person(long userId, Cookie session) {}

  @BeforeEach
  void setUp() {
    fake.reset();
    kakao.reset();
    jdbc.update("delete from ai_month");
    fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    answer =
        "{\"rows\":[{\"no\":1,\"ids\":[%d],\"unitWeightG\":180}]}"
            .formatted(catalog.entries().getFirst().id());
    fake.respondWith(answer);
  }

  @AfterEach
  void clean() {
    fake.reset();
    jdbc.update("delete from ai_month");
  }

  @Test
  void 탈퇴하면_그_계정의_결과만_지운다() throws Exception {
    Person haram = person("하람");
    Person minji = person("민지");
    analyze(haram).andExpect(status().isOk());
    analyze(minji).andExpect(status().isOk());
    assertThat(recent.find(key(haram))).isPresent();

    withdraw(haram);

    assertThat(recent.find(key(haram))).isEmpty();
    assertThat(recent.find(key(minji))).isPresent();
  }

  @Test
  void 분석하는_사이_탈퇴하면_끝난_결과를_다시_남기지_않는다() throws Exception {
    Person haram = person("하람");
    fake.respondBy(
        request -> {
          withdraw(haram);
          return answer;
        });

    analyze(haram).andExpect(status().isNotFound());

    assertThat(fake.calls()).hasSize(1);
    assertThat(recent.find(key(haram))).isEmpty();
  }

  @Test
  void 만료된_결과는_분석_요청이_없어도_정해진_간격으로_지운다() {
    assertThat(scheduled.getScheduledTasks())
        .anyMatch(task -> task.toString().contains("RecentEstimates.dropExpired"));
  }

  private Person person(String name) throws Exception {
    long id = KAKAO.incrementAndGet();
    long userId = fixtures.user(id);
    fixtures.member(trip, userId, name, Instant.now());
    preferences.update(userId, "TEXT", true, 1);
    return new Person(userId, Sessions.login(mvc, id));
  }

  private Key key(Person who) {
    return new Key(who.userId(), "가상짐", CatalogPrompt.catalogVersion(catalog.entries()));
  }

  private ResultActions analyze(Person who) throws Exception {
    return mvc.perform(
        post("/trips/{t}/item-analyses", publicId(trip))
            .cookie(who.session())
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"rows\":[{\"clientRowId\":\"a\",\"name\":\"가상짐\",\"quantity\":1}]}"));
  }

  private void withdraw(Person who) {
    try {
      mvc.perform(delete("/me").cookie(who.session()).with(csrf()))
          .andExpect(status().isNoContent());
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }
}
