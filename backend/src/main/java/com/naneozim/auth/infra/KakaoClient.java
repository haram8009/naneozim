package com.naneozim.auth.infra;

import java.net.URI;

/** 카카오 로그인 호출. 테스트와 로컬 실행에서는 가짜 구현으로 바꾼다. */
public interface KakaoClient {

  /** 카카오 인가 주소. 동의 항목은 따로 요청하지 않고 사용자 ID만 쓴다(stories S3). */
  URI authorizeUri(String state);

  /** 인가 코드를 토큰으로 바꾸고 카카오 사용자 ID를 가져온다. 실패하면 {@link KakaoLoginException}. */
  long fetchUserId(String code);
}
