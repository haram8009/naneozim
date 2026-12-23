package com.naneozim.auth;

import static com.naneozim.support.Sessions.lastCookie;
import static com.naneozim.support.Sessions.lastSetCookieHeader;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// POST /auth/logout (메뉴의 로그아웃, #425)
@IntegrationTest
class LogoutTest {

  @Autowired MockMvc mvc;

  @Test
  void 로그아웃하면_세션_쿠키를_지우고_그_세션으로는_다시_들어올_수_없다() throws Exception {
    Cookie session = Sessions.login(mvc, 42511);

    MockHttpServletResponse response =
        logout(session).andExpect(status().isNoContent()).andReturn().getResponse();

    assertThat(lastSetCookieHeader(response, "SESSION"))
        .startsWith("SESSION=;")
        .contains("Max-Age=0");
    mvc.perform(get("/me").cookie(session))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  @Test
  void 다른_기기의_로그인은_그대로다() throws Exception {
    Cookie phone = Sessions.login(mvc, 42512);
    Cookie laptop = Sessions.login(mvc, 42512);

    logout(phone).andExpect(status().isNoContent());

    mvc.perform(get("/me").cookie(laptop)).andExpect(status().isOk());
  }

  @Test
  void 로그아웃하면_CSRF_토큰을_새로_준다() throws Exception {
    Cookie session = Sessions.login(mvc, 42513);
    Cookie before = xsrf(session);

    Cookie after = lastCookie(logout(session, before).andReturn().getResponse(), "XSRF-TOKEN");

    assertThat(after.getValue()).isNotBlank().isNotEqualTo(before.getValue());
  }

  @Test
  void CSRF_토큰_없이는_로그아웃되지_않는다() throws Exception {
    Cookie session = Sessions.login(mvc, 42514);

    mvc.perform(post("/auth/logout").cookie(session)).andExpect(status().isForbidden());

    mvc.perform(get("/me").cookie(session)).andExpect(status().isOk());
  }

  @Test
  void 로그인하지_않으면_401_UNAUTHENTICATED이다() throws Exception {
    mvc.perform(post("/auth/logout"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  private ResultActions logout(Cookie session) throws Exception {
    return logout(session, xsrf(session));
  }

  private ResultActions logout(Cookie session, Cookie xsrf) throws Exception {
    return mvc.perform(
        post("/auth/logout").cookie(session, xsrf).header("X-XSRF-TOKEN", xsrf.getValue()));
  }

  private Cookie xsrf(Cookie session) throws Exception {
    return lastCookie(
        mvc.perform(get("/me").cookie(session)).andReturn().getResponse(), "XSRF-TOKEN");
  }
}
