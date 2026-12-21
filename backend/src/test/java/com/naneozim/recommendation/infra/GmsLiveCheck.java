package com.naneozim.recommendation.infra;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.web.client.RestClient;

/**
 * 실제 GMS에 한 번 보내 strict json_schema와 store=false가 통하는지 본다(ADR 0008, T05). 네트워크와 키가 필요해 ./gradlew
 * check에서는 건너뛴다. 키를 넣은 셸에서 {@code GMS_LIVE=true ./gradlew test --tests '*GmsLiveCheck'}로 돌린다. 키는
 * 출력하지 않는다.
 */
@EnabledIfEnvironmentVariable(named = "GMS_LIVE", matches = "true")
class GmsLiveCheck {

  @Test
  void 오키나와_6월_태그를_strict_스키마로_받는다() {
    String baseUrl =
        System.getenv()
            .getOrDefault("OPENAI_BASE_URL", "https://gms.ssafy.io/gmsapi/api.openai.com/v1");
    String model = System.getenv("PACKING_MODEL");
    OpenAiProperties properties =
        new OpenAiProperties(baseUrl, System.getenv("OPENAI_API_KEY"), model);
    assertThat(properties.isConfigured()).as("OPENAI_API_KEY와 PACKING_MODEL이 있어야 한다").isTrue();
    OpenAiResponsesClient client = new OpenAiResponsesClient(properties, RestClient.builder());
    Map<String, Object> schema =
        Map.of(
            "type",
            "object",
            "properties",
            Map.of(
                "known", Map.of("type", "boolean"),
                "tags",
                    Map.of(
                        "type",
                        "array",
                        "items",
                        Map.of(
                            "type",
                            "string",
                            "enum",
                            List.of(
                                "HOT",
                                "COLD",
                                "RAINY",
                                "STRONG_SUN",
                                "MOSQUITO",
                                "WATER",
                                "HIKING",
                                "SNOW")))),
            "required",
            List.of("known", "tags"),
            "additionalProperties",
            false);
    ResponsesRequest request =
        new ResponsesRequest(
            "여행지의 그 달에 보통 해당하는 태그만 고른다. 모르는 곳이면 known=false.",
            "목적지: 오키나와 / 국내·국제: 국제 / 출발 월: 6",
            "destination_tags",
            schema,
            500);

    long start = System.nanoTime();
    ResponsesOutcome outcome = client.send(request, Duration.ofSeconds(8));
    long latencyMs = (System.nanoTime() - start) / 1_000_000;

    System.out.printf("GMS_LIVE model=%s latencyMs=%d outcome=%s%n", model, latencyMs, outcome);
    assertThat(outcome).isInstanceOf(ResponsesOutcome.Completed.class);
  }
}
