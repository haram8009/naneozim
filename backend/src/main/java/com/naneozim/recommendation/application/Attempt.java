package com.naneozim.recommendation.application;

import java.time.Duration;

/** 몇 번째 시도인지와 그때 기다리는 시간(ai-packing.md 7장). */
public enum Attempt {
  /** 첫 시도: 4초. */
  FIRST(Duration.ofSeconds(4)),
  /** 사용자가 누른 다시 불러오기: 8초. */
  RETRY(Duration.ofSeconds(8));

  private final Duration timeout;

  Attempt(Duration timeout) {
    this.timeout = timeout;
  }

  public Duration timeout() {
    return timeout;
  }
}
