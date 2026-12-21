package com.naneozim.recommendation.infra;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

/**
 * AI 모델 호출 설정(ADR 0008). 환경 변수 OPENAI_BASE_URL, OPENAI_API_KEY, PACKING_MODEL로 준다. 키나 모델이 비어 있으면 추천
 * 기능을 끈 것으로 본다(api.md OFF).
 */
@ConfigurationProperties("openai")
public record OpenAiProperties(String baseUrl, String apiKey, String model) {

  public boolean isConfigured() {
    return StringUtils.hasText(apiKey) && StringUtils.hasText(model);
  }

  // 키가 로그에 남지 않게 가린다(ai-packing.md 6장)
  @Override
  public String toString() {
    return "OpenAiProperties[baseUrl=%s, apiKey=%s, model=%s]"
        .formatted(baseUrl, StringUtils.hasText(apiKey) ? "***" : "", model);
  }
}
