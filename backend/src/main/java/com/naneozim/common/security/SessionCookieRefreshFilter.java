package com.naneozim.common.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import org.springframework.session.web.http.CookieSerializer;
import org.springframework.session.web.http.CookieSerializer.CookieValue;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 로그인을 쓸 때마다 30일 연장한다(log 12/09 로그인 세션 기간). Spring Session은 세션 ID가 바뀔 때만 쿠키를 쓰므로, 쿠키로 온 세션이 살아 있으면
 * 같은 ID로 쿠키를 다시 써서 Max-Age를 늘린다. 세션을 꺼내면서 유휴 시간(last_access_time)도 함께 늘어난다. 이 요청에서 세션 ID가 바뀌거나 세션이
 * 끝나면 Spring Session이 뒤에 쓰는 Set-Cookie가 이긴다.
 */
class SessionCookieRefreshFilter extends OncePerRequestFilter {

  private final CookieSerializer cookieSerializer;

  SessionCookieRefreshFilter(CookieSerializer cookieSerializer) {
    this.cookieSerializer = cookieSerializer;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    HttpSession session = request.getSession(false);
    if (session != null && request.isRequestedSessionIdValid()) {
      cookieSerializer.writeCookieValue(new CookieValue(request, response, session.getId()));
    }
    chain.doFilter(request, response);
  }
}
