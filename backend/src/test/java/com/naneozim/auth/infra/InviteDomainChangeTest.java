package com.naneozim.auth.infra;

import static com.naneozim.support.Sessions.lastCookie;
import static com.naneozim.support.Sessions.state;
import static com.naneozim.support.TripFixtures.publicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.support.IntegrationTest;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.net.URI;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.util.UriComponentsBuilder;

@IntegrationTest
@TestPropertySource(
    properties = {
      "app.public-origin=https://new.example.test",
      "kakao.redirect-uri=https://new.example.test/api/auth/kakao/callback",
      "kakao.client-id=test-client"
    })
class InviteDomainChangeTest {
  private static final String ORIGIN = "https://new.example.test";
  private static final long MEMBER = 347000001L;

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired KakaoHttpClient kakao;

  @Test
  @DisplayName("NT04·NT12·NT75 이전 초대 경로로 재인증하면 마지막 방과 다른 초대 대상 방을 확인한다")
  void 이전_세션_없이_재인증하면_같은_초대_경로와_방을_유지한다() throws Exception {
    TripFixtures fixtures = new TripFixtures(jdbc);
    long user = fixtures.user(MEMBER);
    long invited = fixtures.trip();
    long recent = fixtures.trip();
    fixtures.member(invited, user, "민지", Instant.now().minusSeconds(60));
    fixtures.member(recent, user, "민지", Instant.now());
    String token = "before-change_" + invited;
    jdbc.update(
        "insert into invite (trip_id, token, created_at) values (?, ?, now())", invited, token);
    String path = URI.create("https://old.example.test/invites/" + token).getRawPath();

    // 이전 주소에서 새 주소로 경로만 전달된 시점부터 검사한다.
    mvc.perform(get(path))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.joinedTripId").value(nullValue()));
    Cookie session = login(path, path, MEMBER);
    mvc.perform(get("/me").cookie(session))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.lastTripId").value(publicId(recent)));
    mvc.perform(get(path).cookie(session))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.joinedTripId").value(publicId(invited)));
    mvc.perform(get("/trips/{tripId}/invite", publicId(invited)).cookie(session))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.inviteUrl").value(ORIGIN + path));

    Cookie stranger = login(path, path, 347000002L);
    mvc.perform(get(path).cookie(stranger))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.joinedTripId").value(nullValue()));
  }

  @Test
  void 이전_주소도_절대_URL로는_로그인_복귀지로_쓰지_않는다() throws Exception {
    login("https://old.example.test/invites/before-change", "/", 347000003L);
  }

  @Test
  void 카카오_인가_주소에는_새_도메인의_콜백만_들어간다() {
    // 로그인 요청은 가짜 카카오가 처리하므로 실제 클라이언트로 주소만 만들고 호출하지 않는다.
    URI authorize = kakao.authorizeUri("test-state");
    assertThat(UriComponentsBuilder.fromUri(authorize).build().getQueryParams().get("redirect_uri"))
        .containsExactly(ORIGIN + "/api/auth/kakao/callback");
  }

  private Cookie login(String redirect, String expected, long kakaoId) throws Exception {
    MockHttpServletResponse login =
        mvc.perform(get("/auth/kakao/login").param("redirect", redirect))
            .andExpect(status().isFound())
            .andReturn()
            .getResponse();
    Cookie before = lastCookie(login, "SESSION");
    MockHttpServletResponse callback =
        mvc.perform(
                get("/auth/kakao/callback")
                    .cookie(before)
                    .param("code", Long.toString(kakaoId))
                    .param("state", state(login)))
            .andExpect(status().isFound())
            .andExpect(redirectedUrl(expected))
            .andReturn()
            .getResponse();
    Cookie after = lastCookie(callback, "SESSION");
    assertThat(after.getValue()).isNotEqualTo(before.getValue());
    return after;
  }
}
