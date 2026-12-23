package com.naneozim.recommendation.application;

import com.naneozim.recommendation.infra.ModelFailure;

/** openapi AiUnavailableReason. AI 결과를 주지 못한 이유(#515). */
public enum AiUnavailableReason {
  DECLINED,
  DISABLED,
  DAILY_LIMIT,
  BUDGET,
  TIMEOUT,
  ERROR;

  static AiUnavailableReason of(ModelFailure failure) {
    return switch (failure) {
      case DECLINED -> DECLINED;
      case OFF -> DISABLED;
      case DAILY_LIMIT -> DAILY_LIMIT;
      case BUDGET -> BUDGET;
      case TIMEOUT -> TIMEOUT;
      // 분당 횟수(RATE_LIMITED)는 잠시 뒤 풀려 하루 한도로 알리지 않는다
      case RATE_LIMITED, REFUSAL, INCOMPLETE, PARSE_ERROR, TOO_MANY_REQUESTS, SERVER_ERROR, OTHER ->
          ERROR;
    };
  }
}
