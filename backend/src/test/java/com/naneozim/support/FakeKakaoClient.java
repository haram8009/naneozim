package com.naneozim.support;

import com.naneozim.auth.infra.KakaoClient;
import com.naneozim.auth.infra.KakaoLoginException;
import java.net.URI;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * 카카오를 부르지 않는 가짜. 인가 코드를 숫자로 주면 그 숫자를 카카오 사용자 ID로 돌려준다. "fail"이면 카카오 실패처럼 던진다. 테스트와 로컬
 * 실행(bootTestRun)에서 쓴다.
 */
public class FakeKakaoClient implements KakaoClient {

  @Override
  public URI authorizeUri(String state) {
    return UriComponentsBuilder.fromUriString("https://kauth.kakao.com/oauth/authorize")
        .queryParam("response_type", "code")
        .queryParam("client_id", "fake")
        .queryParam("state", state)
        .build()
        .toUri();
  }

  @Override
  public long fetchUserId(String code) {
    try {
      return Long.parseLong(code);
    } catch (NumberFormatException e) {
      throw new KakaoLoginException("가짜 카카오 실패: " + code, e);
    }
  }

  @Override
  public void unlink(long kakaoUserId) {
    // 끊을 실제 연결이 없다
  }
}
