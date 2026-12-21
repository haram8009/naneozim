package com.naneozim.recommendation.infra;

/** 모델 호출이 쓸 결과를 주지 못한 이유. 어느 것이든 다시 시도하지 않는다(ai-packing.md 3장). */
public enum ModelFailure {
  /** 키나 모델이 없어 추천 기능이 꺼져 있다. 부르지 않았다. */
  OFF,
  /** 계정당 분당 횟수를 넘었다. 부르지 않았다. */
  RATE_LIMITED,
  /** 모델이 답을 거절했다. */
  REFUSAL,
  /** status가 incomplete다(출력 토큰 한도 등으로 잘림). */
  INCOMPLETE,
  /** 응답이나 output_text를 정해 둔 형식으로 읽지 못했다. */
  PARSE_ERROR,
  /** 공급자가 429를 줬다(GMS 할당량·호출 제한 포함). */
  TOO_MANY_REQUESTS,
  /** 공급자가 5xx를 줬다. */
  SERVER_ERROR,
  /** 정한 시간 안에 응답이 끝나지 않았다. */
  TIMEOUT,
  /** 그 밖의 오류(4xx, 연결 실패 등). */
  OTHER
}
