package com.naneozim.carriage;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.carriage.application.MyBagCheck;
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

// 확정은 검사하는 동안 필수 짐 수량 수정를 멤버 행 잠금으로 기다리게 한다 (Confirmation, GitHub #154).
// 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class ConfirmationLockTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @MockitoSpyBean MyBagCheck bagCheck;

  @Test
  void 확정이_검사하는_동안_필수_짐_수량을_바꾸면_확정이_끝난_뒤_확정이_풀린다() throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    long trip = fixtures.trip();
    long kakao = 1_400_910_000L + trip;
    fixtures.member(trip, fixtures.user(kakao), "하람", null);
    Cookie haram = Sessions.login(mvc, kakao);
    mvc.perform(
            put("/trips/{t}/me/baggage", publicId(trip))
                .cookie(haram)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"noFlight\":true}"))
        .andExpect(status().isOk());
    long id = create(haram, trip, "{\"category\":\"REQUIRED\",\"name\":\"여권\"}");
    Cookie otherDevice = Sessions.login(mvc, kakao);

    // 검사를 시작한 확정이 끝나기 전에 다른 기기에서 필수 짐 수량을 바꾼다
    CompletableFuture<Integer>[] changeQuantity = new CompletableFuture[1];
    boolean[] waitedOnLock = new boolean[1];
    boolean[] doneDuringCheck = new boolean[1];
    doAnswer(
            call -> {
              changeQuantity[0] =
                  CompletableFuture.supplyAsync(
                      () -> {
                        try {
                          return mvc.perform(
                                  patch("/trips/{t}/items/{id}", publicId(trip), id)
                                      .cookie(otherDevice)
                                      .with(csrf())
                                      .contentType(MediaType.APPLICATION_JSON)
                                      .content("{\"version\":0,\"quantity\":2}"))
                              .andReturn()
                              .getResponse()
                              .getStatus();
                        } catch (Exception e) {
                          throw new IllegalStateException(e);
                        }
                      });
              // 늦게 끝나는 것만 보지 않고, 그 요청이 이 확정 트랜잭션의 잠금을 기다리는지 DB에서 확인한다(이 스레드의 연결이 확정 트랜잭션이다)
              for (int i = 0; i < 50 && !waitedOnLock[0] && !changeQuantity[0].isDone(); i++) {
                waitedOnLock[0] = blockingOthers();
                if (!waitedOnLock[0]) {
                  Thread.sleep(100);
                }
              }
              doneDuringCheck[0] = changeQuantity[0].isDone();
              return call.callRealMethod();
            })
        .when(bagCheck)
        .check(anyLong(), anyLong());

    int confirm =
        mvc.perform(post("/trips/{t}/me/confirmation", publicId(trip)).cookie(haram).with(csrf()))
            .andReturn()
            .getResponse()
            .getStatus();

    assertThat(waitedOnLock[0]).isTrue();
    assertThat(doneDuringCheck[0]).isFalse();
    assertThat(confirm).isEqualTo(200);
    assertThat(changeQuantity[0].get(10, TimeUnit.SECONDS)).isEqualTo(200);
    // 확정 뒤에 수량이 바뀌면 확정이 풀린다(S19)
    assertThat(
            jdbc.queryForObject(
                "select confirmed_at is null from member where trip_id = ?", Boolean.class, trip))
        .isTrue();
    assertThat(
            jdbc.queryForObject(
                "select quantity from required_item_state where item_id = ?", Integer.class, id))
        .isEqualTo(2);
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
                post("/trips/{t}/items", publicId(trip))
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
