package com.naneozim.recommendation.application;

import java.time.Duration;

/** 어떤 호출인지와 그때 기다리는 시간(ai-packing.md 5·7장). */
public enum Attempt {
  /** 여행지 추천의 첫 시도: 4초. */
  FIRST(Duration.ofSeconds(4)),
  /** 사용자가 누른 다시 불러오기: 8초. */
  RETRY(Duration.ofSeconds(8)),
  /** 이름 매칭: reasoning을 켜서 6초(log 12/22, #328). 다시 시도하지 않는다. */
  NAME_MATCH(Duration.ofSeconds(6));

  private final Duration timeout;

  Attempt(Duration timeout) {
    this.timeout = timeout;
  }

  public Duration timeout() {
    return timeout;
  }
}
