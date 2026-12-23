package com.naneozim.recommendation.application;

import com.naneozim.member.application.AiAvailability;
import com.naneozim.recommendation.infra.OpenAiProperties;
import com.naneozim.recommendation.infra.ResponsesClient;
import org.springframework.stereotype.Component;

/** AI를 켜 둔 설정인지 한곳에서 본다. 화면에 알리는 값과 실제 호출({@link AiBudget})이 어긋나지 않게 한다(#528). */
@Component
class AiSwitch implements AiAvailability {
  private final AiBudget.Prices prices;
  private final OpenAiProperties provider;
  private final ResponsesClient client;

  AiSwitch(
      AiBudget.Prices prices,
      OpenAiProperties provider,
      ResponsesClient client) {
    this.prices = prices;
    this.provider = provider;
    this.client = client;
  }

  /** 이름 매칭과 자동 분석이 함께 쓴다. 이름 매칭만 끄는 스위치는 보지 않는다. */
  @Override
  public boolean text() {
    return client.isEnabled() && callable(prices.textEnabled());
  }

  @Override
  public boolean photo() {
    return client.isEnabled() && callable(prices.photoEnabled());
  }

  /** 이 항목을 켰고, 비용표에 있는 모델을 허용한 주소로 부르는지. */
  boolean callable(boolean channelEnabled) {
    return channelEnabled
        && prices.valid(provider.model())
        && (!prices.directOnly() || "https://api.openai.com/v1".equals(provider.baseUrl()));
  }
}
