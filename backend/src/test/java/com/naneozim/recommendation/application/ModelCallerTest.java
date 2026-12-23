package com.naneozim.recommendation.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.naneozim.recommendation.application.ModelResult.Failure;
import com.naneozim.recommendation.application.ModelResult.Success;
import com.naneozim.recommendation.infra.ModelFailure;
import com.naneozim.recommendation.infra.ResponsesRequest;
import com.naneozim.support.FakeResponsesClient;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

// T05 외부 호출 공통 처리: 끄기, 계정당 횟수 제한, 시간 제한, 스키마 읽기, 로그 마스킹(ai-packing.md 3·6·7장)
@ExtendWith(OutputCaptureExtension.class)
class ModelCallerTest {

  static final long USER = 7;
  static final ResponsesRequest REQUEST =
      new ResponsesRequest(
          "지시문", "목적지: 오키나와 / 국내·국제: 국제 / 출발 월: 6", "destination_tags", Map.of(), 500);

  record Tags(boolean known, List<String> tags) {}

  FakeResponsesClient client = new FakeResponsesClient();
  SimpleMeterRegistry meters = new SimpleMeterRegistry();
  CallRateLimiter limiter = new CallRateLimiter();
  ModelCaller caller =
      new ModelCaller(
          client,
          JsonMapper.builder().build(),
          meters,
          (id, attempt, req, send) ->
              limiter.tryAcquire(req.schemaName(), id)
                  ? send.get()
                  : new com.naneozim.recommendation.infra.ResponsesOutcome.Failed(
                      ModelFailure.RATE_LIMITED));

  private double calls(String result, String reason) {
    return meters
        .counter(
            "naneozim.ai.model.calls",
            "schema",
            "destination_tags",
            "result",
            result,
            "reason",
            reason)
        .count();
  }

  @Test
  void 완료된_응답을_스키마_타입으로_읽는다() {
    client.respondWith("{\"known\":true,\"tags\":[\"HOT\",\"RAINY\"]}");

    ModelResult<Tags> result = caller.call(USER, REQUEST, Tags.class, Attempt.FIRST);

    assertThat(result).isEqualTo(new Success<>(new Tags(true, List.of("HOT", "RAINY"))));
  }

  @Test
  void 첫_시도는_4초_다시_불러오기는_8초까지_기다린다() {
    client.respondWith("{\"known\":false,\"tags\":[]}");

    caller.call(USER, REQUEST, Tags.class, Attempt.FIRST);
    caller.call(USER, REQUEST, Tags.class, Attempt.RETRY);

    assertThat(client.calls())
        .extracting(FakeResponsesClient.Call::timeout)
        .containsExactly(Duration.ofSeconds(4), Duration.ofSeconds(8));
  }

  @Test
  void output_text가_JSON이_아니거나_비면_파싱_실패() {
    for (String text : List.of("오키나와는 더워요", "null", "")) {
      client.respondWith(text);
      assertThat(caller.call(USER, REQUEST, Tags.class, Attempt.FIRST))
          .as(text)
          .isEqualTo(new Failure<>(ModelFailure.PARSE_ERROR));
    }
  }

  @Test
  void 클라이언트의_실패_유형을_그대로_돌려준다() {
    for (ModelFailure failure :
        List.of(
            ModelFailure.REFUSAL,
            ModelFailure.INCOMPLETE,
            ModelFailure.TOO_MANY_REQUESTS,
            ModelFailure.SERVER_ERROR,
            ModelFailure.TIMEOUT)) {
      client.failWith(failure);
      assertThat(caller.call(USER + failure.ordinal(), REQUEST, Tags.class, Attempt.FIRST))
          .isEqualTo(new Failure<>(failure));
    }
  }

  @Test
  void 꺼져_있으면_부르지_않고_OFF() {
    client.setEnabled(false);

    assertThat(caller.call(USER, REQUEST, Tags.class, Attempt.FIRST))
        .isEqualTo(new Failure<>(ModelFailure.OFF));
    assertThat(client.calls()).isEmpty();
  }

  @Test
  void 같은_계정이_1분에_6번째_부르면_부르지_않고_RATE_LIMITED() {
    client.respondWith("{\"known\":false,\"tags\":[]}");
    for (int i = 0; i < 5; i++) {
      assertThat(caller.call(USER, REQUEST, Tags.class, Attempt.FIRST)).isInstanceOf(Success.class);
    }

    assertThat(caller.call(USER, REQUEST, Tags.class, Attempt.RETRY))
        .isEqualTo(new Failure<>(ModelFailure.RATE_LIMITED));
    assertThat(client.calls()).hasSize(5);
  }

  @Test
  void 트랜잭션_안에서_부르면_외부를_부르지_않고_막는다() {
    client.respondWith("{\"known\":false,\"tags\":[]}");
    TransactionSynchronizationManager.setActualTransactionActive(true);
    try {
      assertThatThrownBy(() -> caller.call(USER, REQUEST, Tags.class, Attempt.FIRST))
          .isInstanceOf(IllegalStateException.class);
    } finally {
      TransactionSynchronizationManager.setActualTransactionActive(false);
    }
    assertThat(client.calls()).isEmpty();
  }

  @Test
  void 로그에는_토큰_수와_지연만_남기고_입력과_응답은_남기지_않는다(CapturedOutput output) {
    client.respondWith("{\"known\":true,\"tags\":[\"MOSQUITO\"]}");
    caller.call(USER, REQUEST, Tags.class, Attempt.FIRST);
    client.failWith(ModelFailure.TIMEOUT);
    caller.call(USER, REQUEST, Tags.class, Attempt.RETRY);

    assertThat(output)
        .contains("inputTokens=100", "outputTokens=10", "latencyMs=", "reason=TIMEOUT")
        .doesNotContain("오키나와", "MOSQUITO", "지시문");
  }

  @Test
  void 호출_결과별로_건수와_지연과_토큰_합계를_센다() {
    client.respondWith("{\"known\":true,\"tags\":[\"HOT\"]}");
    caller.call(USER, REQUEST, Tags.class, Attempt.FIRST);
    caller.call(USER, REQUEST, Tags.class, Attempt.FIRST);
    client.failWith(ModelFailure.TIMEOUT);
    caller.call(USER, REQUEST, Tags.class, Attempt.RETRY);
    client.respondWith("JSON 아님");
    caller.call(USER, REQUEST, Tags.class, Attempt.FIRST);

    assertThat(calls("OK", "NONE")).isEqualTo(2);
    assertThat(calls("FAILED", "TIMEOUT")).isEqualTo(1);
    assertThat(calls("FAILED", "PARSE_ERROR")).isEqualTo(1);
    assertThat(
            meters
                .timer("naneozim.ai.model.latency", "schema", "destination_tags", "result", "OK")
                .count())
        .isEqualTo(2);
    assertThat(
            meters
                .timer(
                    "naneozim.ai.model.latency", "schema", "destination_tags", "result", "FAILED")
                .count())
        .isEqualTo(2);
    // 가짜는 완료 응답마다 입력 100, 출력 10토큰. 실패(TIMEOUT)는 0
    assertThat(
            meters
                .counter("naneozim.ai.model.tokens", "schema", "destination_tags", "type", "input")
                .count())
        .isEqualTo(300);
    assertThat(
            meters
                .counter("naneozim.ai.model.tokens", "schema", "destination_tags", "type", "output")
                .count())
        .isEqualTo(30);
  }

  @Test
  void 꺼져_있거나_횟수를_넘어_부르지_않은_것도_이유별로_센다() {
    client.respondWith("{\"known\":false,\"tags\":[]}");
    for (int i = 0; i < 6; i++) {
      caller.call(USER, REQUEST, Tags.class, Attempt.FIRST);
    }
    client.setEnabled(false);
    caller.call(USER, REQUEST, Tags.class, Attempt.FIRST);

    assertThat(calls("OK", "NONE")).isEqualTo(5);
    assertThat(calls("SKIPPED", "RATE_LIMITED")).isEqualTo(1);
    assertThat(calls("SKIPPED", "OFF")).isEqualTo(1);
    assertThat(
            meters.find("naneozim.ai.model.latency").timers().stream()
                .mapToLong(t -> t.count())
                .sum())
        .as("부르지 않은 것은 지연에 넣지 않는다")
        .isEqualTo(5);
  }

  @Test
  void 지표_태그에는_스키마와_결과만_있고_입력과_계정은_없다() {
    client.respondWith("{\"known\":true,\"tags\":[\"MOSQUITO\"]}");
    caller.call(USER, REQUEST, Tags.class, Attempt.FIRST);
    client.failWith(ModelFailure.SERVER_ERROR);
    caller.call(USER, REQUEST, Tags.class, Attempt.FIRST);

    List<Tag> tags =
        meters.getMeters().stream().map(Meter::getId).flatMap(id -> id.getTags().stream()).toList();
    assertThat(tags).extracting(Tag::getKey).containsOnly("schema", "result", "reason", "type");
    assertThat(tags)
        .extracting(Tag::getValue)
        .noneMatch(v -> v.contains("오키나와") || v.contains("MOSQUITO") || v.equals("7"));
  }
}
