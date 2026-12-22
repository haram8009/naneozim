package com.naneozim.common.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** 이 브라우저의 로그인을 끝낸다(로그아웃, 회원 탈퇴). 쿠키는 Spring Session이 지운다. 로그인한 동안 쓴 CSRF 토큰도 새로 바꾼다. */
@Component
public class SignOut {

  private final CsrfTokenRotation csrfTokenRotation;

  SignOut(CsrfTokenRotation csrfTokenRotation) {
    this.csrfTokenRotation = csrfTokenRotation;
  }

  public void end(HttpServletRequest request) {
    HttpSession session = request.getSession(false);
    if (session != null) {
      session.invalidate();
    }
    SecurityContextHolder.clearContext();
    csrfTokenRotation.rotate(request);
  }
}
