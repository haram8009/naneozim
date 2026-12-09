package com.naneozim.common.security;

import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * 지금 요청의 로그인한 사용자. 생성된 XxxApi 메서드는 인자를 바꿀 수 없어 {@code @AuthenticationPrincipal}을 붙이지 못하므로 이것으로 받는다.
 */
@Component
public class CurrentUser {

  /** 로그인이 없으면 401(ExceptionTranslationFilter → UNAUTHENTICATED). 보호된 경로에서는 필터가 먼저 막는다. */
  public LoginUser get() {
    Authentication auth =
        SecurityContextHolder.getContextHolderStrategy().getContext().getAuthentication();
    if (auth != null && auth.getPrincipal() instanceof LoginUser user) {
      return user;
    }
    throw new AuthenticationCredentialsNotFoundException("로그인이 필요해요.");
  }
}
