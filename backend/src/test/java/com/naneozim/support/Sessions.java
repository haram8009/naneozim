package com.naneozim.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import jakarta.servlet.http.Cookie;
import java.net.URI;
import java.util.List;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.util.UriComponentsBuilder;

/** 테스트에서 실제 흐름(로그인 → 가짜 카카오 → 콜백)으로 로그인한 세션을 만든다. */
public final class Sessions {

  private Sessions() {}

  /** 카카오 사용자 ID로 로그인하고 SESSION 쿠키를 돌려준다. */
  public static Cookie login(MockMvc mvc, long kakaoUserId) throws Exception {
    MockHttpServletResponse login = mvc.perform(get("/auth/kakao/login")).andReturn().getResponse();
    Cookie session = lastCookie(login, "SESSION");
    MockHttpServletResponse callback =
        mvc.perform(
                get("/auth/kakao/callback")
                    .cookie(session)
                    .param("code", String.valueOf(kakaoUserId))
                    .param("state", state(login)))
            .andReturn()
            .getResponse();
    return lastCookie(callback, "SESSION");
  }

  /** 카카오 인가 주소에 담아 보낸 state. */
  public static String state(MockHttpServletResponse loginResponse) {
    return UriComponentsBuilder.fromUri(URI.create(loginResponse.getRedirectedUrl()))
        .build()
        .getQueryParams()
        .getFirst("state");
  }

  /** 같은 이름의 Set-Cookie가 여러 번 나가면 브라우저는 마지막 것을 쓴다. */
  public static Cookie lastCookie(MockHttpServletResponse response, String name) {
    List<Cookie> found =
        java.util.Arrays.stream(response.getCookies())
            .filter(c -> c.getName().equals(name))
            .toList();
    return found.isEmpty() ? null : found.getLast();
  }

  /** 그 이름의 Set-Cookie 헤더 원문 중 마지막. 속성(SameSite …)을 볼 때 쓴다. */
  public static String lastSetCookieHeader(MockHttpServletResponse response, String name) {
    return response.getHeaders("Set-Cookie").stream()
        .filter(h -> h.startsWith(name + "="))
        .reduce((a, b) -> b)
        .orElse(null);
  }
}
