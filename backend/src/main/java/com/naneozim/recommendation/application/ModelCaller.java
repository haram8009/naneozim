package com.naneozim.recommendation.application;

import com.naneozim.recommendation.application.ModelResult.Failure;
import com.naneozim.recommendation.application.ModelResult.Success;
import com.naneozim.recommendation.infra.ModelFailure;
import com.naneozim.recommendation.infra.ResponsesClient;
import com.naneozim.recommendation.infra.ResponsesOutcome;
import com.naneozim.recommendation.infra.ResponsesOutcome.Completed;
import com.naneozim.recommendation.infra.ResponsesOutcome.Failed;
import com.naneozim.recommendation.infra.ResponsesRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * 모델 호출 공통 처리(T05). 꺼져 있거나 계정당 횟수를 넘으면 부르지 않고, 부른 결과는 스키마 타입으로 읽는다. 실패는 다시 시도하지 않고 이유만 돌려준다. 여행지
 * 태그(T)와 이름 매칭(N)이 함께 쓴다.
 *
 * <p>로그에는 스키마 이름, 결과, 지연, 토큰 수만 남긴다. 입력, 응답 본문, 키는 남기지 않는다(ai-packing.md 6장).
 */
@Component
public class ModelCaller {

  private static final Logger log = LoggerFactory.getLogger(ModelCaller.class);

  private final ResponsesClient client;
  private final CallRateLimiter limiter;
  private final JsonMapper json;

  ModelCaller(ResponsesClient client, CallRateLimiter limiter, JsonMapper json) {
    this.client = client;
    this.limiter = limiter;
    this.json = json;
  }

  /** 추천 기능이 켜져 있는지(키와 모델이 있음). 꺼져 있으면 {@link #call}은 OFF로 끝난다. */
  public boolean isEnabled() {
    return client.isEnabled();
  }

  /**
   * 트랜잭션 밖에서 부른다(ai-packing.md 4장). 안에서 부르면 DB 연결과 행 잠금을 쥔 채 최대 8초를 기다리게 되므로 {@link
   * IllegalStateException}으로 막는다. 그 밖의 실패는 던지지 않고 {@link ModelResult.Failure}로 돌려준다.
   */
  public <T> ModelResult<T> call(
      long userId, ResponsesRequest request, Class<T> type, Attempt attempt) {
    if (TransactionSynchronizationManager.isActualTransactionActive()) {
      throw new IllegalStateException("모델 호출은 트랜잭션 밖에서 한다");
    }
    if (!client.isEnabled()) {
      return new Failure<>(ModelFailure.OFF);
    }
    if (!limiter.tryAcquire(request.schemaName(), userId)) {
      log.info(
          "model call skipped schema={} reason={}",
          request.schemaName(),
          ModelFailure.RATE_LIMITED);
      return new Failure<>(ModelFailure.RATE_LIMITED);
    }
    long start = System.nanoTime();
    ResponsesOutcome outcome = client.send(request, attempt.timeout());
    long latencyMs = (System.nanoTime() - start) / 1_000_000;
    ModelResult<T> result =
        switch (outcome) {
          case Completed completed -> read(completed.outputText(), type);
          case Failed failed -> new Failure<>(failed.failure());
        };
    log.info(
        "model call schema={} attempt={} result={} latencyMs={} inputTokens={} outputTokens={}",
        request.schemaName(),
        attempt,
        result instanceof Failure<T> f ? "FAILED reason=" + f.reason() : "OK",
        latencyMs,
        outcome.usage().inputTokens(),
        outcome.usage().outputTokens());
    return result;
  }

  private <T> ModelResult<T> read(String outputText, Class<T> type) {
    try {
      T value = json.readValue(outputText, type);
      return value == null ? new Failure<>(ModelFailure.PARSE_ERROR) : new Success<>(value);
    } catch (JacksonException e) {
      return new Failure<>(ModelFailure.PARSE_ERROR);
    }
  }
}
