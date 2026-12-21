package com.naneozim.carriage;

import static com.naneozim.support.TripFixtures.publicId;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.item.application.MyItems;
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

// 반입 미리보기는 내 짐 목록, 허용량, 규칙을 한 스냅샷에서 읽는다 (GitHub #172). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class CarriagePreviewSnapshotTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @MockitoSpyBean MyItems myItems;

  @Test
  void 목록을_읽은_뒤_다른_기기가_항공편_없음을_저장해도_같은_시점으로_판정한다() throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    long trip = fixtures.trip();
    long kakao = 1_400_920_000L + trip;
    fixtures.member(trip, fixtures.user(kakao), "하람", null);
    Cookie haram = Sessions.login(mvc, kakao);
    Cookie otherDevice = Sessions.login(mvc, kakao);

    // 내 짐 목록을 읽은 직후 다른 기기에서 '항공편 없음'을 저장하고 커밋한다
    doAnswer(
            call -> {
              Object items = call.callRealMethod();
              CompletableFuture.runAsync(
                      () -> {
                        try {
                          mvc.perform(
                                  put("/trips/{t}/me/baggage", publicId(trip))
                                      .cookie(otherDevice)
                                      .with(csrf())
                                      .contentType(MediaType.APPLICATION_JSON)
                                      .content("{\"noFlight\":true}"))
                              .andExpect(status().isOk());
                        } catch (Exception e) {
                          throw new IllegalStateException(e);
                        }
                      })
                  .join();
              return items;
            })
        .when(myItems)
        .list(anyLong(), anyLong());

    // 목록을 읽은 시점에는 항공편이 있었으니 판정이 있다
    mvc.perform(
            get("/trips/{t}/me/carriage-preview", publicId(trip))
                .cookie(haram)
                .param("name", "보조배터리")
                .param("quantity", "1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.carriage.CHECKED.result").value("FORBIDDEN"));
  }
}
