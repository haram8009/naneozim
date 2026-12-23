package com.naneozim.auth;

import static com.naneozim.support.Sessions.lastCookie;
import static com.naneozim.support.Sessions.state;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.auth.application.UserService;
import com.naneozim.common.security.LoginUser;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

// GET /auth/kakao/login, GET /auth/kakao/callback (api.md 여행방·초대·참여, 카카오는 가짜)
@IntegrationTest
class KakaoLoginTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired UserService users;

  @Test
  void 로그인하면_state를_담아_카카오_인가_주소로_보낸다() throws Exception {
    MockHttpServletResponse response =
        mvc.perform(get("/auth/kakao/login").param("redirect", "/invites/abc"))
            .andExpect(status().isFound())
            .andReturn()
            .getResponse();

    assertThat(response.getRedirectedUrl()).startsWith("https://kauth.kakao.com/oauth/authorize?");
    assertThat(state(response)).hasSizeGreaterThanOrEqualTo(32);
    assertThat(lastCookie(response, "SESSION")).isNotNull();
  }

  @Test
  void state는_로그인할_때마다_다르다() throws Exception {
    String first = state(mvc.perform(get("/auth/kakao/login")).andReturn().getResponse());
    String second = state(mvc.perform(get("/auth/kakao/login")).andReturn().getResponse());
    assertThat(first).isNotEqualTo(second);
  }

  @Test
  void 콜백에_성공하면_세션_ID를_바꿔_로그인하고_redirect로_보낸다() throws Exception {
    MockHttpServletResponse login =
        mvc.perform(get("/auth/kakao/login").param("redirect", "/invites/abc?x=1"))
            .andReturn()
            .getResponse();
    Cookie before = lastCookie(login, "SESSION");

    MockHttpServletResponse callback =
        mvc.perform(
                get("/auth/kakao/callback")
                    .cookie(before)
                    .param("code", "with-email")
                    .param("state", state(login)))
            .andExpect(status().isFound())
            .andExpect(redirectedUrl("/invites/abc?x=1"))
            .andReturn()
            .getResponse();

    Cookie after = lastCookie(callback, "SESSION");
    assertThat(after.getValue()).isNotEqualTo(before.getValue());
    assertThat(isLoggedIn(after)).isTrue();
    assertThat(isLoggedIn(before)).isFalse();
    // 세션의 사용자가 카카오 1001의 app_user인지: 그 사람의 방이 /me에 보인다
    TripFixtures fixtures = new TripFixtures(jdbc);
    long trip = fixtures.trip();
    fixtures.member(trip, fixtures.user(1001), "하람", Instant.now());
    mvc.perform(get("/me").cookie(after))
        .andExpect(jsonPath("$.lastTripId").value(TripFixtures.publicId(trip)))
        .andExpect(jsonPath("$.email").value("traveler@example.com"));
    mvc.perform(get("/me").cookie(Sessions.login(mvc, 1002)))
        .andExpect(jsonPath("$.email").isEmpty());
  }

  @Test
  void 같은_카카오_계정으로_두_번_로그인해도_사용자는_한_명이다() throws Exception {
    Sessions.login(mvc, 2002);
    Sessions.login(mvc, 2002);

    assertThat(
            jdbc.queryForObject(
                "select count(*) from app_user where kakao_user_id = 2002", Integer.class))
        .isEqualTo(1);
  }

  @Test
  void 같은_브라우저에서_로그인을_두_번_시작해도_먼저_시작한_로그인을_마칠_수_있다() throws Exception {
    MockHttpServletResponse first =
        mvc.perform(get("/auth/kakao/login").param("redirect", "/invites/first"))
            .andReturn()
            .getResponse();
    Cookie session = lastCookie(first, "SESSION");
    MockHttpServletResponse second =
        mvc.perform(get("/auth/kakao/login").cookie(session).param("redirect", "/invites/second"))
            .andReturn()
            .getResponse();

    mvc.perform(
            get("/auth/kakao/callback")
                .cookie(session)
                .param("code", "6006")
                .param("state", state(first)))
        .andExpect(status().isFound())
        .andExpect(redirectedUrl("/invites/first"));
    assertThat(state(first)).isNotEqualTo(state(second));
  }

  @Test
  void 같은_세션에서_로그인을_동시에_시작해도_둘_다_마칠_수_있다() throws Exception {
    MockHttpServletResponse first = mvc.perform(get("/auth/kakao/login")).andReturn().getResponse();
    Cookie session = lastCookie(first, "SESSION");
    int threads = 6;
    ExecutorService pool = Executors.newFixedThreadPool(threads);
    CountDownLatch start = new CountDownLatch(1);
    List<String> states = new ArrayList<>();
    try {
      List<Future<String>> results = new ArrayList<>();
      for (int i = 0; i < threads; i++) {
        String redirect = "/invites/t" + i;
        results.add(
            pool.submit(
                () -> {
                  start.await();
                  return state(
                      mvc.perform(
                              get("/auth/kakao/login").cookie(session).param("redirect", redirect))
                          .andReturn()
                          .getResponse());
                }));
      }
      start.countDown();
      for (Future<String> result : results) {
        states.add(result.get());
      }
    } finally {
      pool.shutdownNow();
    }

    Cookie current = session;
    for (int i = 0; i < threads; i++) {
      MockHttpServletResponse callback =
          mvc.perform(
                  get("/auth/kakao/callback")
                      .cookie(current)
                      .param("code", "8008")
                      .param("state", states.get(i)))
              .andExpect(status().isFound())
              .andExpect(redirectedUrl("/invites/t" + i))
              .andReturn()
              .getResponse();
      current = lastCookie(callback, "SESSION");
    }
  }

  @Test
  void 한_번_쓴_state는_다시_쓸_수_없다() throws Exception {
    MockHttpServletResponse login = mvc.perform(get("/auth/kakao/login")).andReturn().getResponse();
    MockHttpServletResponse callback =
        mvc.perform(
                get("/auth/kakao/callback")
                    .cookie(lastCookie(login, "SESSION"))
                    .param("code", "8009")
                    .param("state", state(login)))
            .andReturn()
            .getResponse();

    mvc.perform(
            get("/auth/kakao/callback")
                .cookie(lastCookie(callback, "SESSION"))
                .param("code", "8009")
                .param("state", state(login)))
        .andExpect(redirectedUrl("/?loginError"));
  }

  @Test
  void 처음_로그인이_동시에_들어와도_사용자는_한_명이다() throws Exception {
    int threads = 8;
    ExecutorService pool = Executors.newFixedThreadPool(threads);
    CountDownLatch start = new CountDownLatch(1);
    try {
      List<Future<LoginUser>> results = new ArrayList<>();
      for (int i = 0; i < threads; i++) {
        results.add(
            pool.submit(
                () -> {
                  start.await();
                  return users.findOrCreate(7007);
                }));
      }
      start.countDown();
      Set<Long> ids = new HashSet<>();
      for (Future<LoginUser> result : results) {
        ids.add(result.get().userId());
      }
      assertThat(ids).hasSize(1);
    } finally {
      pool.shutdownNow();
    }
    assertThat(
            jdbc.queryForObject(
                "select count(*) from app_user where kakao_user_id = 7007", Integer.class))
        .isEqualTo(1);
  }

  @ParameterizedTest
  @ValueSource(strings = {"https://evil.com", "//evil.com", "/\\evil.com", "evil", ""})
  void 같은_사이트의_경로가_아닌_redirect는_루트로_바꾼다(String redirect) throws Exception {
    MockHttpServletResponse login =
        mvc.perform(get("/auth/kakao/login").param("redirect", redirect)).andReturn().getResponse();

    mvc.perform(
            get("/auth/kakao/callback")
                .cookie(lastCookie(login, "SESSION"))
                .param("code", "3003")
                .param("state", state(login)))
        .andExpect(status().isFound())
        .andExpect(redirectedUrl("/"));
  }

  @Test
  @DisplayName("NT10 카카오 로그인을 취소하면 로그인 없이 미리보기로 돌아온다")
  void 취소하면_로그인_없이_redirect로_돌아온다() throws Exception {
    MockHttpServletResponse login =
        mvc.perform(get("/auth/kakao/login").param("redirect", "/invites/abc"))
            .andReturn()
            .getResponse();
    Cookie session = lastCookie(login, "SESSION");

    MockHttpServletResponse callback =
        mvc.perform(
                get("/auth/kakao/callback")
                    .cookie(session)
                    .param("error", "access_denied")
                    .param("state", state(login)))
            .andExpect(status().isFound())
            .andExpect(redirectedUrl("/invites/abc"))
            .andReturn()
            .getResponse();

    Cookie after = lastCookie(callback, "SESSION");
    assertThat(isLoggedIn(after != null ? after : session)).isFalse();
  }

  @Test
  void state가_다르면_로그인하지_않고_loginError로_보낸다() throws Exception {
    MockHttpServletResponse login = mvc.perform(get("/auth/kakao/login")).andReturn().getResponse();
    Cookie session = lastCookie(login, "SESSION");

    mvc.perform(
            get("/auth/kakao/callback")
                .cookie(session)
                .param("code", "4004")
                .param("state", "other"))
        .andExpect(status().isFound())
        .andExpect(redirectedUrl("/?loginError"));

    assertThat(isLoggedIn(session)).isFalse();
  }

  @Test
  void 세션_없이_콜백이_오면_loginError로_보낸다() throws Exception {
    mvc.perform(get("/auth/kakao/callback").param("code", "4005").param("state", "any"))
        .andExpect(status().isFound())
        .andExpect(redirectedUrl("/?loginError"));
  }

  @Test
  void 카카오가_실패하면_loginError로_보낸다() throws Exception {
    MockHttpServletResponse login = mvc.perform(get("/auth/kakao/login")).andReturn().getResponse();
    Cookie session = lastCookie(login, "SESSION");

    mvc.perform(
            get("/auth/kakao/callback")
                .cookie(session)
                .param("code", "fail")
                .param("state", state(login)))
        .andExpect(status().isFound())
        .andExpect(redirectedUrl("/?loginError"));

    assertThat(isLoggedIn(session)).isFalse();
  }

  // GET /me가 200이면 로그인한 것이다
  private boolean isLoggedIn(Cookie session) throws Exception {
    return mvc.perform(get("/me").cookie(session)).andReturn().getResponse().getStatus() == 200;
  }
}
