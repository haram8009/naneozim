package com.naneozim.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.carriage.application.MyBagCheck;
import com.naneozim.carriage.application.PackedWeights;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

// 내 짐 응답은 목록, 무게 합계, 확정 시각을 한 스냅샷에서 읽고, 확정은 검사하는 동안 짐 목록을 바꾸는 분류 바꾸기를 막는다 (GitHub #154).
// 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class MyItemsSnapshotTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @MockitoSpyBean PackedWeights weights;
  @MockitoSpyBean MyBagCheck bagCheck;

  @Test
  void 목록을_읽은_뒤_다른_요청이_무게를_바꿔도_목록과_합계가_같은_상태다() throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    long trip = fixtures.trip();
    long kakao = 1_400_900_000L + trip;
    fixtures.member(trip, fixtures.user(kakao), "하람", null);
    Cookie haram = Sessions.login(mvc, kakao);
    String created =
        mvc.perform(
                post("/trips/{t}/items", trip)
                    .cookie(haram)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"category\":\"PERSONAL\",\"name\":\"하의\",\"weightG\":300,"
                            + "\"location\":\"CHECKED\"}"))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    long id = ((Number) JsonPath.read(created, "$.id")).longValue();

    // 목록을 읽은 뒤 합계를 읽기 직전에 다른 트랜잭션이 무게를 바꾸고 확정하고 커밋한다
    doAnswer(
            call -> {
              CompletableFuture.runAsync(
                      () -> {
                        jdbc.update("update item set weight_g = 900 where id = ?", id);
                        jdbc.update(
                            "update member set confirmed_at = now() where trip_id = ?", trip);
                      })
                  .join();
              return call.callRealMethod();
            })
        .when(weights)
        .byMember(anyLong());

    mvc.perform(get("/trips/{t}/me/items", trip).cookie(haram))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[?(@.item.id == " + id + ")].item.weightG").value(300))
        .andExpect(jsonPath("$.bag.checkedTotalG").value(300))
        .andExpect(jsonPath("$.confirmedAt").isEmpty());
  }

  @Test
  void 확정이_검사하는_동안_필수_짐을_개인_짐으로_바꾸는_요청은_확정이_끝난_뒤_반영된다() throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    long trip = fixtures.trip();
    long kakao = 1_400_910_000L + trip;
    fixtures.member(trip, fixtures.user(kakao), "하람", null);
    Cookie haram = Sessions.login(mvc, kakao);
    mvc.perform(
            put("/trips/{t}/me/baggage", trip)
                .cookie(haram)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"noFlight\":true}"))
        .andExpect(status().isOk());
    long id = create(haram, trip, "{\"category\":\"REQUIRED\",\"name\":\"여권\"}");
    Cookie otherDevice = Sessions.login(mvc, kakao);

    // 검사를 시작한 확정이 끝나기 전에 다른 기기에서 그 필수 짐을 개인 짐으로 바꾼다
    CompletableFuture<Integer>[] recategorize = new CompletableFuture[1];
    boolean[] waitedOnLock = new boolean[1];
    boolean[] doneDuringCheck = new boolean[1];
    doAnswer(
            call -> {
              recategorize[0] =
                  CompletableFuture.supplyAsync(
                      () -> {
                        try {
                          return mvc.perform(
                                  patch("/trips/{t}/items/{id}", trip, id)
                                      .cookie(otherDevice)
                                      .with(csrf())
                                      .contentType(MediaType.APPLICATION_JSON)
                                      .content("{\"version\":0,\"category\":\"PERSONAL\"}"))
                              .andReturn()
                              .getResponse()
                              .getStatus();
                        } catch (Exception e) {
                          throw new IllegalStateException(e);
                        }
                      });
              // 늦게 끝나는 것만 보지 않고, 그 요청이 이 확정 트랜잭션의 잠금을 기다리는지 DB에서 확인한다(이 스레드의 연결이 확정 트랜잭션이다)
              for (int i = 0; i < 50 && !waitedOnLock[0] && !recategorize[0].isDone(); i++) {
                waitedOnLock[0] = blockingOthers();
                if (!waitedOnLock[0]) {
                  Thread.sleep(100);
                }
              }
              doneDuringCheck[0] = recategorize[0].isDone();
              return call.callRealMethod();
            })
        .when(bagCheck)
        .check(anyLong(), anyLong());

    int confirm =
        mvc.perform(post("/trips/{t}/me/confirmation", trip).cookie(haram).with(csrf()))
            .andReturn()
            .getResponse()
            .getStatus();

    assertThat(waitedOnLock[0]).isTrue();
    assertThat(doneDuringCheck[0]).isFalse();
    assertThat(confirm).isEqualTo(200);
    assertThat(recategorize[0].get(10, TimeUnit.SECONDS)).isEqualTo(200);
    // 확정 뒤에 분류가 바뀌었다. 개인으로 바꾸기는 확정을 풀지 않는다(S19)
    assertThat(
            jdbc.queryForObject(
                "select confirmed_at is not null from member where trip_id = ?",
                Boolean.class,
                trip))
        .isTrue();
    assertThat(jdbc.queryForObject("select category from item where id = ?", String.class, id))
        .isEqualTo("PERSONAL");
  }

  /** 지금 연결의 트랜잭션이 잡은 잠금을 다른 연결이 기다리는 중인지. */
  private boolean blockingOthers() {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "select exists (select 1 from pg_stat_activity"
                + " where pg_backend_pid() = any(pg_blocking_pids(pid)))",
            Boolean.class));
  }

  private long create(Cookie login, long trip, String body) throws Exception {
    String created =
        mvc.perform(
                post("/trips/{t}/items", trip)
                    .cookie(login)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return ((Number) JsonPath.read(created, "$.id")).longValue();
  }
}
