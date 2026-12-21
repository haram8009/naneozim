package com.naneozim.recommendation.infra;

import java.time.Duration;

/** Responses API 호출. 테스트에서는 가짜 구현으로 바꾼다. */
public interface ResponsesClient {

  /** 키와 모델이 있어 부를 수 있는지. */
  boolean isEnabled();

  /** 한 번 부른다. 재시도하지 않고, timeout 안에 끝나지 않으면 {@link ModelFailure#TIMEOUT}. 예외를 던지지 않는다. */
  ResponsesOutcome send(ResponsesRequest request, Duration timeout);
}
