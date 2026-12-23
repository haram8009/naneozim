package com.naneozim.auth.infra;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 카카오 앱 설정. 환경 변수 KAKAO_CLIENT_ID, KAKAO_CLIENT_SECRET, KAKAO_REDIRECT_URI, KAKAO_ADMIN_KEY로 준다.
 * 어드민 키가 비면 연결 해제만 실패하고 로그인은 그대로 된다.
 */
@ConfigurationProperties("kakao")
public record KakaoProperties(
    String clientId, String clientSecret, String redirectUri, String adminKey) {

  // 비밀 값이 로그에 남지 않게 뺀다
  @Override
  public String toString() {
    return "KakaoProperties[clientId=%s, redirectUri=%s]".formatted(clientId, redirectUri);
  }
}
