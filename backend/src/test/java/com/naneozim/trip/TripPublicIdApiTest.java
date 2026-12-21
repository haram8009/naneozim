package com.naneozim.trip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import jakarta.servlet.http.Cookie;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

// 여행방 주소와 응답에는 DB 순번 대신 공개 ID를 쓴다(#305, ADR 0009). 모든 응답은 계약 검사가 openapi.yaml과 대조한다
@IntegrationTest
class TripPublicIdApiTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(1_000_305_000);
  private static final LocalDate START = LocalDate.now(ZoneId.of("Asia/Seoul")).plusDays(9);
  private static final String SHAPE = "[A-Za-z0-9_-]{12}";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  Cookie host;
  String publicId;
  long internalId;

  @BeforeEach
  void setUp() throws Exception {
    host = Sessions.login(mvc, KAKAO_IDS.incrementAndGet());
    String created =
        mvc.perform(
                post("/trips")
                    .cookie(host)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {"destination":"오사카","route":"INTERNATIONAL","startDate":"%s",
                         "endDate":"%s","hostName":"하람"}
                        """
                            .formatted(START, START.plusDays(3))))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    publicId = JsonPath.read(created, "$.tripId");
    internalId =
        jdbc.queryForObject("select id from trip where public_id = ?", Long.class, publicId);
  }

  @Test
  @DisplayName("NT109 방을 만들면 DB 순번이 아닌 12자 공개 ID를 준다")
  void 방을_만들면_내부_순번이_아닌_12자_공개_ID를_돌려준다() {
    assertThat(publicId).matches(SHAPE).isNotEqualTo(Long.toString(internalId));
  }

  @Test
  @DisplayName("NT109 공개 ID 주소로 홈을 연다")
  void 공개_ID로_홈을_열면_방_ID도_공개_ID다() throws Exception {
    mvc.perform(get("/trips/{t}", publicId).cookie(host))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.trip.id").value(publicId));
  }

  @Test
  void 공개_ID로_여행방_아래_API를_부른다() throws Exception {
    mvc.perform(get("/trips/{t}/me/items", publicId).cookie(host)).andExpect(status().isOk());
  }

  @Test
  @DisplayName("NT110 옛 숫자 주소는 멤버라도 404다")
  void 멤버라도_내부_숫자_ID로_열면_없는_방과_같은_404다() throws Exception {
    mvc.perform(get("/trips/{t}", internalId).cookie(host))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
  }

  @Test
  @DisplayName("NT110 모양이 틀린 ID는 400이 아니라 404다")
  void 모양이_틀린_공개_ID는_400이_아니라_404다() throws Exception {
    for (String wrong : new String[] {"abc", publicId + "x", "abc.def.ghij", "abcdefghij!!"}) {
      mvc.perform(get("/trips/{t}", wrong).cookie(host))
          .andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
    }
  }

  @Test
  @DisplayName("NT110 없는 공개 ID는 404다")
  void 모양은_맞지만_없는_공개_ID는_404다() throws Exception {
    mvc.perform(get("/trips/{t}", "zzzzzzzzzzzz").cookie(host))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("TRIP_NOT_FOUND"));
  }

  @Test
  @DisplayName("NT109 사이트를 다시 열면 같은 공개 ID의 방으로 간다")
  void 내가_마지막으로_연_방은_공개_ID로_준다() throws Exception {
    mvc.perform(get("/me").cookie(host))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.lastTripId").value(publicId));
  }
}
