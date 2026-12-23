package com.naneozim.support;

import com.naneozim.auth.infra.KakaoClient;
import com.naneozim.auth.infra.KakaoLoginException;
import java.net.URI;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.LongConsumer;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * 카카오를 부르지 않는 가짜. 인가 코드를 숫자로 주면 그 숫자를 카카오 사용자 ID로 돌려준다. "fail"이면 카카오 실패처럼 던진다. 테스트와 로컬
 * 실행(bootTestRun)에서 쓴다.
 */
public class FakeKakaoClient implements KakaoClient {

  private static final LongConsumer SUCCEED = kakaoUserId -> {};

  private final List<Long> unlinked = new CopyOnWriteArrayList<>();
  private volatile LongConsumer onUnlink = SUCCEED;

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
  public Profile fetchProfile(String code) {
    if ("with-email".equals(code)) {
      return new Profile(1001, "traveler@example.com");
    }
    try {
      return new Profile(Long.parseLong(code), null);
    } catch (NumberFormatException e) {
      throw new KakaoLoginException("가짜 카카오 실패: " + code, e);
    }
  }

  @Override
  public void unlink(long kakaoUserId) {
    unlinked.add(kakaoUserId);
    onUnlink.accept(kakaoUserId);
  }

  /** 연결 해제를 이 동작으로 바꾼다. 실패시키려면 예외를 던진다. 컨텍스트를 함께 쓰므로 테스트가 끝나면 {@link #reset}을 부른다. */
  public void onUnlink(LongConsumer action) {
    onUnlink = action;
  }

  /** 연결 해제를 부른 카카오 사용자 ID. 실패한 호출도 센다. */
  public List<Long> unlinked() {
    return List.copyOf(unlinked);
  }

  public void reset() {
    onUnlink = SUCCEED;
    unlinked.clear();
  }
}
