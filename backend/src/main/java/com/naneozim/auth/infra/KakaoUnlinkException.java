package com.naneozim.auth.infra;

/**
 * 카카오 연결 해제가 실패했다. 카카오 응답에는 키가, 클라이언트 예외에는 응답 본문이 실릴 수 있어 원인 예외를 붙이지 않는다. 메시지에는 상태·오류 코드나 예외 종류만
 * 담는다.
 */
public class KakaoUnlinkException extends RuntimeException {

  public KakaoUnlinkException(String message) {
    super(message);
  }
}
