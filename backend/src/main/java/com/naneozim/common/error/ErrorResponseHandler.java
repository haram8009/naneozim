package com.naneozim.common.error;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** 모든 4xx·5xx를 { code, message, latest? }로 바꾼다(api.md 오류 코드). */
@RestControllerAdvice
class ErrorResponseHandler {

  private static final Logger log = LoggerFactory.getLogger(ErrorResponseHandler.class);

  private final String appVersion;

  ErrorResponseHandler(@Value("${naneozim.app-version}") String appVersion) {
    this.appVersion = appVersion;
  }

  @ExceptionHandler(ApiException.class)
  ResponseEntity<ErrorResponse> handle(ApiException e) {
    return respond(ErrorCodes.status(e.code()), e.code(), e.getMessage(), e.latest());
  }

  /**
   * 컨트롤러 안에서 난 Spring Security 예외는 다시 던져 필터(ExceptionTranslationFilter)가 SecurityErrorResponses로
   * 401·403을 쓰게 한다. 아래 500 처리로 새지 않게 한다.
   */
  @ExceptionHandler({AccessDeniedException.class, AuthenticationException.class})
  void security(Exception e) throws Exception {
    throw e;
  }

  @ExceptionHandler({
    HttpMessageNotReadableException.class,
    MethodArgumentTypeMismatchException.class
  })
  ResponseEntity<ErrorResponse> unreadable(Exception e) {
    return respond(ErrorCode.INVALID_INPUT);
  }

  /**
   * 그 밖의 예외. Spring MVC가 내는 요청 오류(검증 실패, 빠진 헤더·쿼리, 지원하지 않는 Content-Type, 없는 주소 …)는 상태를 보고 없는
   * 주소·메서드면 NOT_FOUND, 그 밖의 4xx면 400 INVALID_INPUT으로 준다. 나머지는 500 INTERNAL_ERROR이고 내용을 드러내지 않으며,
   * 기록에는 앱 버전과 예외 종류·위치만 남긴다.
   */
  @ExceptionHandler(Exception.class)
  ResponseEntity<ErrorResponse> other(Exception e) {
    if (e instanceof org.springframework.web.ErrorResponse springError) {
      int status = springError.getStatusCode().value();
      if (status == 404 || status == 405) {
        return respond(
            HttpStatus.valueOf(status),
            ErrorCode.NOT_FOUND,
            ErrorCodes.defaultMessage(ErrorCode.NOT_FOUND),
            null);
      }
      if (status == 401) {
        return respond(ErrorCode.UNAUTHENTICATED);
      }
      if (status == 403) {
        return respond(ErrorCode.FORBIDDEN);
      }
      if (springError.getStatusCode().is4xxClientError()) {
        return respond(ErrorCode.INVALID_INPUT);
      }
    }
    // 메시지는 남기지 않는다: SQL DETAIL의 행 값이나 입력 원문이 실릴 수 있다(#344)
    log.error("처리하지 못한 예외 version={} {}", appVersion, SafeThrowable.describe(e));
    return respond(ErrorCode.INTERNAL_ERROR);
  }

  private ResponseEntity<ErrorResponse> respond(ErrorCode code) {
    return respond(ErrorCodes.status(code), code, ErrorCodes.defaultMessage(code), null);
  }

  private ResponseEntity<ErrorResponse> respond(
      HttpStatus status, ErrorCode code, String message, Object latest) {
    return ResponseEntity.status(status).body(new ErrorResponse(code, message, latest));
  }
}
