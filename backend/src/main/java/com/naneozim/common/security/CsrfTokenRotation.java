package com.naneozim.common.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 로그인할 때 CSRF 토큰을 새로 준다. Spring Security의 로그인 필터를 쓰지 않아 CsrfAuthenticationStrategy가 돌지 않으므로 직접 한다.
 * 로그인 전에 심어 둔 토큰을 로그인 뒤에 쓸 수 없게 한다.
 */
@Component
public class CsrfTokenRotation {

  private final CsrfTokenRepository csrfTokens;

  CsrfTokenRotation(CsrfTokenRepository csrfTokens) {
    this.csrfTokens = csrfTokens;
  }

  public void rotate(HttpServletRequest request) {
    HttpServletResponse response =
        ((ServletRequestAttributes) RequestContextHolder.currentRequestAttributes()).getResponse();
    csrfTokens.saveToken(csrfTokens.generateToken(request), request, response);
  }
}
