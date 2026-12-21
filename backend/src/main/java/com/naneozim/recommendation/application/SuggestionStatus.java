package com.naneozim.recommendation.application;

/** 처음 짐 고르기 제안의 상태(openapi SuggestionStatus). READY가 아니면 기본 짐만 준다. */
public enum SuggestionStatus {
  /** 추천 있음. */
  READY,
  /** 여행지를 알아보지 못했거나 태그가 0개다. 다시 불러오기 없음. */
  NONE,
  /** 시간 초과·외부 오류·횟수 제한. 다시 불러오기 가능. */
  FAILED,
  /** 추천 기능을 꺼 둠. */
  OFF
}
