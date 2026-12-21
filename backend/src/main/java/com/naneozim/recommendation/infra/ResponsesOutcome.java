package com.naneozim.recommendation.infra;

/** Responses API 호출 결과. 완료면 output_text 원문, 아니면 실패 이유. */
public sealed interface ResponsesOutcome {

  Usage usage();

  /** status가 completed이고 output_text가 있다. */
  record Completed(String outputText, Usage usage) implements ResponsesOutcome {}

  record Failed(ModelFailure failure, Usage usage) implements ResponsesOutcome {

    public Failed(ModelFailure failure) {
      this(failure, Usage.NONE);
    }
  }

  /** 토큰 수. 응답에 없으면 0. */
  record Usage(int inputTokens, int outputTokens) {
    public static final Usage NONE = new Usage(0, 0);
  }
}
