package com.naneozim.recommendation;

import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.naneozim.support.FakeResponsesClient;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

// 텍스트 분석 끄기(AI_TEXTENABLED=false). 켜 봐야 소용없는 전송 동의를 먼저 묻지 않는다
@IntegrationTest
@TestPropertySource(properties = "ai.text-enabled=false")
class ItemAnalysisSwitchOffTest {

  private static final long KAKAO = 2_439_900_001L;

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired FakeResponsesClient fake;

  @Test
  void 텍스트_분석을_꺼_뒀으면_동의하지_않았어도_OFF다() throws Exception {
    fake.reset();
    TripFixtures fixtures = new TripFixtures(jdbc);
    long trip = fixtures.trip();
    fixtures.member(trip, fixtures.user(KAKAO), "하람", Instant.now());
    Cookie haram = Sessions.login(mvc, KAKAO);

    mvc.perform(
            post("/trips/{t}/item-analyses", publicId(trip))
                .cookie(haram)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"rows\":[{\"clientRowId\":\"a\",\"name\":\"가상짐\",\"quantity\":1},"
                        + "{\"clientRowId\":\"b\",\"name\":\"보조배터리\",\"quantity\":1}]}"))
        .andExpect(jsonPath("$.rows[0].status").value("OFF"))
        .andExpect(jsonPath("$.rows[1].status").value("MATCHED"));
    assertThat(fake.calls()).isEmpty();
  }
}
