package com.naneozim.common.security;

import static com.naneozim.support.Sessions.lastCookie;
import static com.naneozim.support.Sessions.lastSetCookieHeader;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

// 세션 쿠키 인증과 CSRF (ADR 0003, log 12/09 로그인 세션 기간·로그인 확인과 CSRF)
@IntegrationTest
@Import(SecurityTest.TestApi.class)
class SecurityTest {

  private static final String CSRF_MESSAGE = "페이지를 새로 고친 뒤 다시 시도해 주세요.";

  @Autowired MockMvc mvc;

  @Test
  void 로그인하지_않고_보호된_API를_부르면_401_UNAUTHENTICATED이다() throws Exception {
    mvc.perform(get("/me"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
        .andExpect(jsonPath("$.message").value("로그인이 필요해요."));
  }

  @Test
  void 헬스_체크는_로그인_없이_부를_수_있다() throws Exception {
    mvc.perform(get("/actuator/health"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("UP"))
        // 구성 요소(DB 등)의 세부는 내보내지 않는다
        .andExpect(jsonPath("$.components").doesNotExist());
  }

  @Test
  void 지표는_내부_포트로만_보고_공개_포트에서는_로그인해도_막는다() throws Exception {
    mvc.perform(get("/actuator/metrics")).andExpect(status().isUnauthorized());
    mvc.perform(get("/actuator/metrics/naneozim.ai.model.calls"))
        .andExpect(status().isUnauthorized());
    Cookie session = Sessions.login(mvc, 5013);
    mvc.perform(get("/actuator/metrics").cookie(session))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));

    // 서버 안(docker compose exec backend curl localhost:8081)에서만 들어오는 포트
    mvc.perform(get("/actuator/metrics").with(onPort(InternalPort.PORT)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.names").isArray());
    mvc.perform(get("/actuator/env").with(onPort(InternalPort.PORT)))
        .andExpect(status().isUnauthorized());
  }

  private static RequestPostProcessor onPort(int port) {
    return request -> {
      request.setLocalPort(port);
      return request;
    };
  }

  @Test
  void 헬스_체크_말고_다른_actuator는_공개하지_않는다() throws Exception {
    mvc.perform(get("/actuator")).andExpect(status().isUnauthorized());
    mvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
    // 공개는 /actuator/health 하나다. 그 아래 구성 요소(DB 등)는 열지 않는다
    mvc.perform(get("/actuator/health/db")).andExpect(status().isUnauthorized());
    Cookie session = Sessions.login(mvc, 5012);
    // 로그인해도 다른 actuator 주소는 막는다(본문은 ErrorResponse, 계약 검사가 본다)
    for (String path :
        new String[] {"/actuator/env", "/actuator/health/db", "/actuator/health/liveness"}) {
      mvc.perform(get(path).cookie(session))
          .andExpect(status().isForbidden())
          .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }
  }

  @Test
  void 초대_미리보기는_로그인_없이_부를_수_있다() throws Exception {
    int status = mvc.perform(get("/invites/some-token")).andReturn().getResponse().getStatus();
    assertThat(status).isNotEqualTo(401);
    mvc.perform(get("/invites/some-token/members")).andExpect(status().isUnauthorized());
  }

  @Test
  void 로그인하지_않고_CSRF_토큰_없이_바꾸는_요청을_보내면_403이_아니라_401이다() throws Exception {
    mvc.perform(post("/trips").contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
        .andExpect(jsonPath("$.message").value("로그인이 필요해요."));
    mvc.perform(delete("/trips/1/items/1")).andExpect(status().isUnauthorized());
  }

  @Test
  void 로그인하지_않고_CSRF_토큰이_틀려도_401이다() throws Exception {
    Cookie xsrf = lastCookie(mvc.perform(get("/me")).andReturn().getResponse(), "XSRF-TOKEN");

    mvc.perform(
            post("/trips")
                .cookie(xsrf)
                .header("X-XSRF-TOKEN", "wrong")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  @Test
  void 끝난_세션_쿠키로_CSRF_토큰_없이_바꾸는_요청을_보내면_401이다() throws Exception {
    Cookie ended = new Cookie("SESSION", "ZW5kZWQtc2Vzc2lvbg");

    mvc.perform(post("/trips").cookie(ended).contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  @Test
  void CSRF_토큰_없이_바꾸는_요청을_보내면_403_FORBIDDEN이다() throws Exception {
    Cookie session = Sessions.login(mvc, 5005);

    mvc.perform(
            post("/trips").cookie(session).contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"))
        .andExpect(jsonPath("$.message").value(CSRF_MESSAGE));
  }

  @Test
  void CSRF_토큰이_틀리면_403_FORBIDDEN이다() throws Exception {
    Cookie session = Sessions.login(mvc, 5006);
    Cookie xsrf = xsrfCookie(session);

    mvc.perform(
            post("/trips")
                .cookie(session, xsrf)
                .header("X-XSRF-TOKEN", "wrong")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"))
        .andExpect(jsonPath("$.message").value(CSRF_MESSAGE));
  }

  @Test
  void XSRF_TOKEN_쿠키_값을_헤더로_보내면_통과한다() throws Exception {
    Cookie session = Sessions.login(mvc, 5007);
    Cookie xsrf = xsrfCookie(session);

    int status =
        mvc.perform(
                post("/trips")
                    .cookie(session, xsrf)
                    .header("X-XSRF-TOKEN", xsrf.getValue())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{}"))
            .andReturn()
            .getResponse()
            .getStatus();
    assertThat(status).isNotIn(401, 403);
  }

  @Test
  void 로그인하면_CSRF_토큰을_새로_주고_로그인_전_토큰은_쓸_수_없다() throws Exception {
    MockHttpServletResponse login = mvc.perform(get("/auth/kakao/login")).andReturn().getResponse();
    Cookie before = lastCookie(login, "XSRF-TOKEN");
    MockHttpServletResponse callback =
        mvc.perform(
                get("/auth/kakao/callback")
                    .cookie(lastCookie(login, "SESSION"), before)
                    .param("code", "5011")
                    .param("state", Sessions.state(login)))
            .andReturn()
            .getResponse();
    Cookie session = lastCookie(callback, "SESSION");
    Cookie after = lastCookie(callback, "XSRF-TOKEN");

    assertThat(after.getValue()).isNotBlank().isNotEqualTo(before.getValue());
    // 브라우저는 이제 새 쿠키를 보낸다. 로그인 전 토큰을 아는 공격자의 헤더는 맞지 않는다
    mvc.perform(
            post("/trips")
                .cookie(session, after)
                .header("X-XSRF-TOKEN", before.getValue())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isForbidden());
  }

  @Test
  void XSRF_TOKEN_쿠키는_프론트가_읽을_수_있게_사이트_전체_경로로_준다() throws Exception {
    MockHttpServletResponse response =
        mvc.perform(get("/auth/kakao/login")).andReturn().getResponse();
    Cookie xsrf = lastCookie(response, "XSRF-TOKEN");

    assertThat(xsrf.getPath()).isEqualTo("/");
    assertThat(xsrf.getSecure()).isTrue();
    assertThat(xsrf.isHttpOnly()).isFalse();
    assertThat(xsrf.getAttribute("SameSite")).isEqualTo("Lax");
  }

  @Test
  void 세션_쿠키는_HttpOnly_Secure_SameSite_Lax이고_30일_유지된다() throws Exception {
    MockHttpServletResponse response =
        mvc.perform(get("/auth/kakao/login")).andReturn().getResponse();
    String header = lastSetCookieHeader(response, "SESSION");

    assertThat(header)
        .contains("Max-Age=2592000")
        .contains("HttpOnly")
        .contains("Secure")
        .contains("SameSite=Lax");
  }

  @Test
  void 로그인한_요청마다_세션_쿠키의_Max_Age를_다시_30일로_준다() throws Exception {
    Cookie session = Sessions.login(mvc, 5008);

    MockHttpServletResponse response =
        mvc.perform(get("/me").cookie(session)).andReturn().getResponse();
    String header = lastSetCookieHeader(response, "SESSION");

    assertThat(header).startsWith("SESSION=" + session.getValue()).contains("Max-Age=2592000");
  }

  @Test
  void 세션이_없는_요청에는_세션_쿠키를_주지_않는다() throws Exception {
    MockHttpServletResponse response = mvc.perform(get("/me")).andReturn().getResponse();
    assertThat(lastCookie(response, "SESSION")).isNull();
  }

  @Test
  void 컨트롤러에서_난_AccessDeniedException은_403_FORBIDDEN이다() throws Exception {
    Cookie session = Sessions.login(mvc, 5009);
    mvc.perform(get("/test-security/denied").cookie(session))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"))
        .andExpect(jsonPath("$.message").value("할 수 없는 요청이에요."));
  }

  @Test
  void 컨트롤러에서_난_AuthenticationException은_401_UNAUTHENTICATED이다() throws Exception {
    Cookie session = Sessions.login(mvc, 5010);
    mvc.perform(get("/test-security/unauthenticated").cookie(session))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  private Cookie xsrfCookie(Cookie session) throws Exception {
    return lastCookie(
        mvc.perform(get("/me").cookie(session)).andReturn().getResponse(), "XSRF-TOKEN");
  }

  @TestConfiguration
  @RestController
  static class TestApi {
    @GetMapping("/test-security/denied")
    void denied() {
      throw new AccessDeniedException("denied");
    }

    @GetMapping("/test-security/unauthenticated")
    void unauthenticated() {
      throw new BadCredentialsException("bad");
    }
  }
}
