package com.naneozim.common.error;

import com.naneozim.openapi.model.ErrorCode;
import java.util.List;

/** 응답으로 내보낼 오류. code의 상태와 기본 message는 {@link ErrorCodes}가 정한다. */
public class ApiException extends RuntimeException {

  private final ErrorCode code;
  private final Object latest;

  private ApiException(ErrorCode code, String message, Object latest) {
    super(message);
    this.code = code;
    this.latest = latest;
  }

  /** code의 기본 message로 응답한다. */
  public static ApiException of(ErrorCode code) {
    return new ApiException(code, ErrorCodes.defaultMessage(code), null);
  }

  /** INVALID_INPUT·FORBIDDEN처럼 경우마다 message가 다를 때(api.md 오류 코드 아래 표). */
  public static ApiException withMessage(ErrorCode code, String message) {
    return new ApiException(code, message, null);
  }

  /** 409 충돌. latest에 최신 값을 담는다. 엔티티가 아니라 보는 사람 기준으로 조립한 응답 DTO(record)만 받는다(ADR 0004). */
  public static ApiException conflict(ErrorCode code, Record latest) {
    return new ApiException(code, ErrorCodes.defaultMessage(code), latest);
  }

  /** 409 충돌인데 message가 경우마다 다를 때(예: "담당자가 {이름}(으)로 먼저 정해졌어요."). */
  public static ApiException conflict(ErrorCode code, String message, Record latest) {
    return new ApiException(code, message, latest);
  }

  /** 409 충돌. latest가 목록일 때(예: CONFIRMATION_BLOCKED의 ConfirmIssue[]). */
  public static ApiException conflict(ErrorCode code, List<? extends Record> latest) {
    return new ApiException(code, ErrorCodes.defaultMessage(code), List.copyOf(latest));
  }

  public ErrorCode code() {
    return code;
  }

  public Object latest() {
    return latest;
  }
}
