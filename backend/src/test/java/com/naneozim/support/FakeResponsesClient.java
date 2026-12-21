package com.naneozim.support;

import com.naneozim.recommendation.infra.ModelFailure;
import com.naneozim.recommendation.infra.ResponsesClient;
import com.naneozim.recommendation.infra.ResponsesOutcome;
import com.naneozim.recommendation.infra.ResponsesOutcome.Completed;
import com.naneozim.recommendation.infra.ResponsesOutcome.Failed;
import com.naneozim.recommendation.infra.ResponsesOutcome.Usage;
import com.naneozim.recommendation.infra.ResponsesRequest;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * GMS를 부르지 않는 가짜. 정해 둔 결과를 돌려주고 받은 요청과 시간 제한을 기록한다. 정하지 않았으면 {@link ModelFailure#OTHER}. 통합
 * 테스트(IntegrationTest)에서 쓴다. bootTestRun은 실제 클라이언트라 키가 없으면 추천이 꺼진다.
 */
public class FakeResponsesClient implements ResponsesClient {

  public record Call(ResponsesRequest request, Duration timeout) {}

  private final List<Call> calls = new CopyOnWriteArrayList<>();
  private volatile boolean enabled = true;
  private volatile ResponsesOutcome next = new Failed(ModelFailure.OTHER);

  /** 이후 호출이 output_text로 이 JSON을 돌려준다. */
  public void respondWith(String outputText) {
    next = new Completed(outputText, new Usage(100, 10));
  }

  public void failWith(ModelFailure failure) {
    next = new Failed(failure);
  }

  public void setEnabled(boolean enabled) {
    this.enabled = enabled;
  }

  public List<Call> calls() {
    return List.copyOf(calls);
  }

  public void reset() {
    calls.clear();
    enabled = true;
    next = new Failed(ModelFailure.OTHER);
  }

  @Override
  public boolean isEnabled() {
    return enabled;
  }

  @Override
  public ResponsesOutcome send(ResponsesRequest request, Duration timeout) {
    calls.add(new Call(request, timeout));
    return next;
  }
}
