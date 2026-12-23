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
import com.naneozim.support.LockWaits;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.sql.Connection;
import java.time.Instant;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import javax.sql.DataSource;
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
  @Autowired DataSource dataSource;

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

  /** 탈퇴가 계정을 잠근 채 커밋하기 전에 답이 온 경우. 저장이 탈퇴를 기다리지 않으면 지운 뒤에 다시 남을 수 있다. */
  @Test
  void 탈퇴하는_중에_답이_오면_탈퇴가_끝나기를_기다렸다가_남기지_않는다() throws Exception {
    Person haram = person("하람");
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try (Connection blocker = dataSource.getConnection()) {
      blocker.setAutoCommit(false);
      try {
        // 탈퇴는 계정을 잠근 다음 여행방을 기다린다
        LockWaits.run(blocker, "select id from trip where id = " + trip + " for update");
        AtomicReference<Future<?>> withdrawal = new AtomicReference<>();
        fake.respondBy(
            request -> {
              withdrawal.set(pool.submit(() -> withdraw(haram)));
              awaitLocks(1);
              return answer;
            });
        Future<Integer> analysis =
            pool.submit(() -> analyze(haram).andReturn().getResponse().getStatus());

        awaitLocks(2); // 저장도 계정 잠금을 기다린다
        blocker.rollback();

        withdrawal.get().get(20, TimeUnit.SECONDS);
        assertThat(analysis.get(20, TimeUnit.SECONDS)).isEqualTo(404);
      } finally {
        blocker.rollback();
      }
    } finally {
      pool.shutdownNow();
    }
    assertThat(recent.find(key(haram))).isEmpty();
  }

  @Test
  void 텍스트_전송을_거절하면_그_계정의_결과만_지운다() throws Exception {
    Person haram = person("하람");
    Person minji = person("민지");
    analyze(haram).andExpect(status().isOk());
    analyze(minji).andExpect(status().isOk());

    preferences.update(haram.userId(), "PHOTO", false, 1);
    preferences.update(haram.userId(), "TEXT", true, 1);
    assertThat(recent.find(key(haram))).as("사진 선택과 다시 허용은 지우지 않는다").isPresent();

    preferences.update(haram.userId(), "TEXT", false, 1);
    assertThat(recent.find(key(haram))).isEmpty();
    assertThat(recent.find(key(minji))).isPresent();
  }

  @Test
  void 분석하는_사이_거절하면_끝난_결과를_남기지_않는다() throws Exception {
    Person haram = person("하람");
    fake.respondBy(
        request -> {
          preferences.update(haram.userId(), "TEXT", false, 1);
          return answer;
        });

    analyze(haram).andExpect(status().isOk());

    assertThat(fake.calls()).hasSize(1);
    assertThat(recent.find(key(haram))).isEmpty();
  }

  /** 거절이 커밋되기 전에 답이 온 경우. 저장은 거절을 기다렸다가 바뀐 선택을 본다. */
  @Test
  void 거절하는_중에_답이_오면_거절이_끝나기를_기다렸다가_남기지_않는다() throws Exception {
    Person haram = person("하람");
    ExecutorService pool = Executors.newSingleThreadExecutor();
    try (Connection refusing = dataSource.getConnection()) {
      refusing.setAutoCommit(false);
      try {
        fake.respondBy(
            request -> {
              try {
                LockWaits.run(
                    refusing,
                    "select id from app_user where id = " + haram.userId() + " for no key update");
                LockWaits.run(
                    refusing,
                    "update ai_preference set enabled = false where channel = 'TEXT' and user_id = "
                        + haram.userId());
              } catch (java.sql.SQLException e) {
                throw new IllegalStateException(e);
              }
              return answer;
            });
        Future<Integer> analysis =
            pool.submit(() -> analyze(haram).andReturn().getResponse().getStatus());
        awaitLocks(1);
        refusing.commit();
        assertThat(analysis.get(20, TimeUnit.SECONDS)).isEqualTo(200);
      } finally {
        refusing.rollback();
      }
    } finally {
      pool.shutdownNow();
    }
    assertThat(recent.find(key(haram))).isEmpty();
  }

  private void awaitLocks(int count) {
    try {
      LockWaits.await(jdbc, count);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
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
