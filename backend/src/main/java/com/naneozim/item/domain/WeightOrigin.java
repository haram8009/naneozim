package com.naneozim.item.domain;

/** 저장한 무게의 출처(item.weight_source). 앞선 것이 우선한다. 모르면 null이다. */
public enum WeightOrigin {
  /** 직접 넣은 무게. 이름을 바꿔도 남는다. */
  USER,
  /** 품목 사전의 예상 무게. */
  CATALOG,
  /** 자동 분석의 AI 예상 무게. 품목과 맞지 않는 짐에만 쓴다. */
  AI
}
