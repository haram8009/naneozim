package com.naneozim.auth.api;

import java.net.URI;
import java.net.URISyntaxException;

/** 로그인 뒤 돌아갈 주소. 같은 사이트의 경로만 받는다(api.md: 아니면 /). */
final class LoginRedirect {

  static final String HOME = "/";
  static final String LOGIN_ERROR = "/?loginError";

  private LoginRedirect() {}

  /**
   * '/'로 시작하는 경로만 그대로 쓴다. '//host'와 '/\host'는 브라우저가 다른 사이트로 읽고, 역슬래시·제어 문자는 브라우저마다 다르게 해석하므로 모두
   * '/'로 바꾼다. 한글 같은 문자는 퍼센트 인코딩하고, URI로 읽을 수 없으면 '/'로 바꾼다.
   */
  static String sanitize(String redirect) {
    if (redirect == null || !redirect.startsWith("/") || redirect.startsWith("//")) {
      return HOME;
    }
    for (int i = 0; i < redirect.length(); i++) {
      char c = redirect.charAt(i);
      if (c == '\\' || Character.isISOControl(c) || Character.isWhitespace(c)) {
        return HOME;
      }
    }
    try {
      URI uri = new URI(redirect);
      if (uri.getScheme() != null || uri.getRawAuthority() != null) {
        return HOME;
      }
      return uri.toASCIIString();
    } catch (URISyntaxException e) {
      return HOME;
    }
  }
}
