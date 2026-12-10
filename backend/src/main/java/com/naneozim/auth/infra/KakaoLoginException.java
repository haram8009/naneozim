package com.naneozim.auth.infra;

/** 카카오 토큰 교환이나 사용자 조회가 실패했다. 콜백은 이때 /?loginError로 보낸다. */
public class KakaoLoginException extends RuntimeException {

  public KakaoLoginException(String message, Throwable cause) {
    super(message, cause);
  }
}
