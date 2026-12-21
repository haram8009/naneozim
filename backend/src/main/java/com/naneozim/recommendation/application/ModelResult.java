package com.naneozim.recommendation.application;

import com.naneozim.recommendation.infra.ModelFailure;

/** 모델 호출 결과: 스키마대로 읽은 값, 아니면 실패 이유. */
public sealed interface ModelResult<T> {

  record Success<T>(T value) implements ModelResult<T> {}

  record Failure<T>(ModelFailure reason) implements ModelResult<T> {}
}
