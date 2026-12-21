package com.naneozim.item;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// 공용 짐 담당자 정하기 (api.md 담당·구매, S6). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class SharedItemAssigneeApiTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  long trip;
  long haram;
  long minji;
  long junho;
  long seoyeon;
  final Map<Long, Cookie> logins = new HashMap<>();
  long kakaoHaram;

  @BeforeEach
  void setUp() throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    trip = fixtures.trip();
    kakaoHaram = 70_000 + trip * 10 + 1;
    haram = member(fixtures, trip, kakaoHaram, "하람");
    minji = member(fixtures, trip, kakaoHaram + 1, "민지");
    junho = member(fixtures, trip, kakaoHaram + 2, "준호");
    seoyeon = member(fixtures, trip, kakaoHaram + 3, "서연");
  }

  @Test
  @DisplayName("NT30 누구나 누구든 담당자로 정하고 바꾸고 취소할 수 있다")
  void 누구나_담당자를_정하고_바꾸고_취소할_수_있다() throws Exception {
    long id = sharedItem();

    assign(minji, id, junho, 0)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.assigneeMemberId").value(junho))
        .andExpect(jsonPath("$.version").value(1));
    assign(seoyeon, id, haram, 1).andExpect(jsonPath("$.assigneeMemberId").value(haram));
    assign(junho, id, null, 2)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.assigneeMemberId").isEmpty())
        .andExpect(jsonPath("$.version").value(3));
    // 같은 사람(미정)을 다시 고르면 오래된 version이어도 바꾸지 않고 200
    assign(minji, id, null, 0).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(3));
  }

  @Test
  @DisplayName("NT31 담당자가 바뀌면 체크가 풀리고 위치는 새 담당자의 기본값이다")
  void 담당자가_바뀌면_체크가_풀리고_위치가_기본값으로_돌아간다() throws Exception {
    long id = sharedItem();
    assign(junho, id, junho, 0);
    // 준호가 기내로 옮기고 챙겼다
    jdbc.update("update item set location = 'CABIN', checked = true where id = ?", id);

    assign(haram, id, minji, 1)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.assigneeMemberId").value(minji))
        .andExpect(jsonPath("$.checked").value(false))
        .andExpect(jsonPath("$.location").value("CHECKED"));
  }

  @Test
  void 오래된_version이면_409와_담당자_이름의_조사를_맞춘_message와_최신_짐이다() throws Exception {
    long id = sharedItem();
    assign(minji, id, minji, 0);

    assign(haram, id, junho, 0)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("SHARED_ITEM_ASSIGNEE_CONFLICT"))
        .andExpect(jsonPath("$.message").value("담당자가 민지로 먼저 정해졌어요."))
        .andExpect(jsonPath("$.latest.assigneeMemberId").value(minji))
        .andExpect(jsonPath("$.latest.version").value(1));
    assign(minji, id, haram, 1);
    assign(junho, id, seoyeon, 1)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.message").value("담당자가 하람으로 먼저 정해졌어요."));
    assign(minji, id, null, 2);
    assign(haram, id, junho, 2)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.message").value("다른 멤버가 먼저 바꿨어요."))
        .andExpect(jsonPath("$.latest.assigneeMemberId").isEmpty());
  }

  @Test
  void 공용_짐이_아니거나_멤버가_아니거나_version이_없으면_400이다() throws Exception {
    long personal = create(haram, "{\"category\":\"PERSONAL\",\"name\":\"부적\"}");
    assign(haram, personal, haram, 0)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
        .andExpect(jsonPath("$.message").value("공용 짐에서만 할 수 있어요."));

    long id = sharedItem();
    TripFixtures fixtures = new TripFixtures(jdbc);
    long stranger = fixtures.member(fixtures.trip(), fixtures.user(kakaoHaram + 9), "남", null);
    assign(haram, id, stranger, 0)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    send(haram, id, "{\"assigneeMemberId\":null}").andExpect(status().isBadRequest());
  }

  @Test
  void 남의_개인_짐과_없는_짐과_멤버가_아닌_방은_404이다() throws Exception {
    long others = create(minji, "{\"category\":\"PERSONAL\",\"name\":\"부적\"}");

    String hidden = assign(haram, others, haram, 0).andReturn().getResponse().getContentAsString();
    String missing =
        assign(haram, 999_999, haram, 0).andReturn().getResponse().getContentAsString();
    assertThat(hidden).isEqualTo(missing).contains("ITEM_NOT_FOUND");
    TripFixtures fixtures = new TripFixtures(jdbc);
    long outsider = member(fixtures, fixtures.trip(), kakaoHaram + 8, "남");
    assign(outsider, others, haram, 0).andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
  }

  @Test
  @DisplayName("NT33 같은 짐에 서로 다른 담당자를 동시에 요청하면 한 건만 성공한다(100회)")
  void 담당자를_동시에_정하면_한_명만_성공한다() throws Exception {
    long[] callers = {haram, minji, junho, seoyeon};
    for (int round = 0; round < 100; round++) {
      long id = sharedItem();
      List<Callable<String>> calls = new ArrayList<>();
      for (long c : callers) {
        calls.add(() -> result(assign(c, id, c, 0)));
      }
      List<String> responses = race(calls);

      String latest = "\"assigneeMemberId\":" + assignee(id);
      assertThat(responses).filteredOn(r -> r.startsWith("200 ")).hasSize(1);
      assertThat(responses)
          .filteredOn(r -> r.startsWith("409 ") && r.contains("SHARED_ITEM_ASSIGNEE_CONFLICT"))
          .hasSize(3)
          .allMatch(r -> r.contains(latest));
    }
  }

  /** 상태 코드와 본문을 "409 {...}" 한 줄로. */
  static String result(ResultActions actions) throws Exception {
    var response = actions.andReturn().getResponse();
    return response.getStatus() + " " + response.getContentAsString();
  }

  private Long assignee(long id) {
    return jdbc.queryForObject("select assignee_member_id from item where id = ?", Long.class, id);
  }

  /** 요청을 모두 준비시킨 뒤 한꺼번에 보낸다. */
  static <T> List<T> race(List<Callable<T>> calls) throws Exception {
    CyclicBarrier start = new CyclicBarrier(calls.size());
    ExecutorService pool = Executors.newFixedThreadPool(calls.size());
    try {
      List<Future<T>> futures = new ArrayList<>();
      for (Callable<T> call : calls) {
        futures.add(pool.submit(() -> race(start, call)));
      }
      List<T> results = new ArrayList<>();
      for (Future<T> future : futures) {
        results.add(future.get(20, TimeUnit.SECONDS));
      }
      return results;
    } finally {
      pool.shutdownNow();
    }
  }

  private static <T> T race(CyclicBarrier start, Callable<T> call) throws Exception {
    start.await();
    return call.call();
  }

  private long member(TripFixtures fixtures, long tripId, long kakaoUserId, String name)
      throws Exception {
    long id = fixtures.member(tripId, fixtures.user(kakaoUserId), name, null);
    logins.put(id, Sessions.login(mvc, kakaoUserId));
    return id;
  }

  private long sharedItem() throws Exception {
    return create(haram, "{\"category\":\"SHARED\",\"name\":\"멀티탭\"}");
  }

  private long create(long caller, String body) throws Exception {
    String json =
        mvc.perform(
                post("/trips/{t}/items", publicId(trip))
                    .cookie(logins.get(caller))
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return Long.parseLong(json.replaceAll("(?s).*\"id\":(\\d+).*", "$1"));
  }

  private ResultActions assign(long caller, long id, Long assignee, long version) throws Exception {
    return send(caller, id, "{\"assigneeMemberId\":" + assignee + ",\"version\":" + version + "}");
  }

  private ResultActions send(long caller, long id, String body) throws Exception {
    return mvc.perform(
        post("/trips/{t}/items/{id}/assignee", publicId(trip), id)
            .cookie(logins.get(caller))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }
}
