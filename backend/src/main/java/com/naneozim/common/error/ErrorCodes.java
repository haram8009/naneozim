package com.naneozim.common.error;

import org.springframework.http.HttpStatus;

/** code마다 상태와 기본 message. 목록은 api.md 오류 코드 표를 그대로 옮긴다. */
final class ErrorCodes {

  private ErrorCodes() {}

  static HttpStatus status(ErrorCode code) {
    return switch (code) {
      case INVALID_INPUT -> HttpStatus.BAD_REQUEST;
      case UNAUTHENTICATED -> HttpStatus.UNAUTHORIZED;
      case FORBIDDEN -> HttpStatus.FORBIDDEN;
      case TRIP_NOT_FOUND, INVITE_NOT_FOUND, ITEM_NOT_FOUND, EXPENSE_NOT_FOUND, NOT_FOUND ->
          HttpStatus.NOT_FOUND;
      case MEMBER_NAME_DUPLICATE,
              TRIP_FULL,
              ITEM_VERSION_CONFLICT,
              SHARED_ITEM_ASSIGNEE_CONFLICT,
              EXPENSE_VERSION_CONFLICT,
              PURCHASE_EXPENSE_EXISTS,
              DISTRIBUTION_CONFLICT,
              CONFIRMATION_BLOCKED,
              CARRIAGE_PROHIBITED,
              IDEMPOTENCY_KEY_REUSED ->
          HttpStatus.CONFLICT;
      case DISTRIBUTION_EXPIRED -> HttpStatus.GONE;
      case RATE_LIMITED -> HttpStatus.TOO_MANY_REQUESTS;
      case INTERNAL_ERROR -> HttpStatus.INTERNAL_SERVER_ERROR;
    };
  }

  static String defaultMessage(ErrorCode code) {
    return switch (code) {
      case UNAUTHENTICATED -> "로그인이 필요해요.";
      case INVALID_INPUT -> "입력한 내용을 다시 확인해 주세요.";
      case FORBIDDEN -> "할 수 없는 요청이에요.";
      case TRIP_NOT_FOUND -> "여행방을 찾을 수 없어요.";
      case INVITE_NOT_FOUND -> "열 수 없는 초대 링크예요. 방장에게 새 링크를 요청하세요.";
      case ITEM_NOT_FOUND -> "짐을 찾을 수 없어요.";
      case EXPENSE_NOT_FOUND -> "지출을 찾을 수 없어요.";
      case MEMBER_NAME_DUPLICATE -> "이미 쓰고 있는 이름이에요.";
      case TRIP_FULL -> "인원이 가득 찼어요.";
      case ITEM_VERSION_CONFLICT, SHARED_ITEM_ASSIGNEE_CONFLICT -> "다른 멤버가 먼저 바꿨어요.";
      case EXPENSE_VERSION_CONFLICT -> "다른 사람이 먼저 수정했어요.";
      case PURCHASE_EXPENSE_EXISTS -> "이미 구매 지출이 있어요. 지출을 지우면 바꿀 수 있어요.";
      case CONFIRMATION_BLOCKED -> "확정하기 전에 고칠 짐이 있어요.";
      case DISTRIBUTION_CONFLICT -> "분배할 짐이나 조건이 바뀌었어요. 다시 계산해 주세요.";
      case DISTRIBUTION_EXPIRED -> "분배안이 만료됐어요. 다시 계산해 주세요.";
      case RATE_LIMITED -> "계산 요청이 많아요. 1분 후 다시 시도해 주세요.";
      case CARRIAGE_PROHIBITED -> "비행기에 실을 수 없는 짐이에요.";
      case IDEMPOTENCY_KEY_REUSED -> "이미 처리한 요청이에요. 다시 시도해 주세요.";
      case NOT_FOUND -> "요청 주소를 다시 확인해 주세요.";
      case INTERNAL_ERROR -> "잠시 후 다시 시도해 주세요.";
    };
  }
}
