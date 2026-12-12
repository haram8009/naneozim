package com.naneozim.view;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.carriage.application.PackedWeights;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

// 내 짐 응답은 목록과 무게 합계를 한 스냅샷에서 읽는다 (GitHub #154). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class MyItemsSnapshotTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @MockitoSpyBean PackedWeights weights;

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

    // 목록을 읽은 뒤 합계를 읽기 직전에 다른 트랜잭션이 무게를 바꾸고 커밋한다
    doAnswer(
            call -> {
              CompletableFuture.runAsync(
                      () -> jdbc.update("update item set weight_g = 900 where id = ?", id))
                  .join();
              return call.callRealMethod();
            })
        .when(weights)
        .byMember(anyLong());

    mvc.perform(get("/trips/{t}/me/items", trip).cookie(haram))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[?(@.item.id == " + id + ")].item.weightG").value(300))
        .andExpect(jsonPath("$.bag.checkedTotalG").value(300));
  }
}
