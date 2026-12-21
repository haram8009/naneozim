package com.naneozim.recommendation.domain;

/** 방을 만들 때 쓴 추천의 상태(api.md 처음 짐 고르기). READY만 태그가 있다. */
public enum RecommendationStatus {
  /** 태그로 추천했다. */
  READY,
  /** 여행지를 알아보지 못했거나 태그가 0개다. */
  NONE,
  /** 추천에 실패해 기본 짐으로 진행했다. */
  SKIPPED,
  /** 추천 기능이 꺼져 있었다. */
  OFF
}
