package com.naneozim.auth.infra;

import java.net.URI;

/** 카카오 로그인 호출. 테스트와 로컬 실행에서는 가짜 구현으로 바꾼다. */
public interface KakaoClient {

  /** 카카오 인가 주소. 동의 항목은 따로 요청하지 않고 사용자 ID만 쓴다(stories S3). */
  URI authorizeUri(String state);

  /** 인가 코드를 토큰으로 바꾸고 카카오 사용자 ID를 가져온다. 실패하면 {@link KakaoLoginException}. */
  long fetchUserId(String code);

  /**
   * 어드민 키로 이 사용자와 앱의 연결을 끊는다(#468). 이미 끊겼거나 없는 계정이면 성공으로 본다. 그 밖에는 {@link KakaoUnlinkException}.
   */
  void unlink(long kakaoUserId);
}
