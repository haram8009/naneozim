package com.naneozim.recommendation.infra;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.naneozim.recommendation.infra.ResponsesOutcome.Completed;
import com.naneozim.recommendation.infra.ResponsesOutcome.Failed;
import com.naneozim.recommendation.infra.ResponsesOutcome.Usage;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * SSAFY GMS를 거쳐 OpenAI Responses API를 부른다(ADR 0008, ai-packing.md 3장). strict json_schema,
 * store=false, 재시도 없음. 로그에는 상태 코드와 실패 유형만 남기고 입력·응답 본문·키는 남기지 않는다.
 */
@Component
@EnableConfigurationProperties(OpenAiProperties.class)
class OpenAiResponsesClient implements ResponsesClient, AutoCloseable {

  private static final Logger log = LoggerFactory.getLogger(OpenAiResponsesClient.class);

  // 호출마다 거는 시간 제한(4~20초)이 넘으면 끊지만, 끊기지 않은 연결이 남지 않도록 가장 긴 제한으로 한 번 더 막는다
  static final Duration MAX_WAIT = Duration.ofSeconds(20);

  private final OpenAiProperties properties;
  private final RestClient http;
  // 전체 시간 제한을 걸기 위해 호출을 따로 돌리고, 넘으면 끊는다
  private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

  @Autowired
  OpenAiResponsesClient(OpenAiProperties properties, RestClient.Builder builder) {
    this(properties, builder.requestFactory(requestFactory()).build());
  }

  OpenAiResponsesClient(OpenAiProperties properties, RestClient http) {
    this.properties = properties;
    this.http = http;
  }

  static JdkClientHttpRequestFactory requestFactory() {
    JdkClientHttpRequestFactory factory =
        new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(MAX_WAIT).build());
    factory.setReadTimeout(MAX_WAIT);
    return factory;
  }

  @Override
  public void close() {
    executor.shutdownNow();
  }

  /**
   * 앱이 뜨면 연결을 미리 준비한다(#329). 첫 HTTPS 호출은 JVM의 클래스 로딩과 TLS 초기화로 0.4~1.2초 더 걸려 실시간 첫 시도의 4초 제한에 걸렸다.
   * 시작을 막지 않게 따로 돌린다.
   */
  @EventListener(ApplicationReadyEvent.class)
  void warmUpOnReady() {
    executor.submit(this::warmUp);
  }

  /**
   * 키를 싣지 않고 {@code GET /models}를 한 번 보낸다. 모델을 부르지 않아 비용이 없고, 응답은 401이든 500이든 버린다. 다시 시도하지 않고 상태
   * 코드와 지연만 남긴다.
   */
  void warmUp() {
    if (!isEnabled()) {
      return;
    }
    long start = System.nanoTime();
    String result;
    try {
      result =
          String.valueOf(
              http.get()
                  .uri(properties.baseUrl() + "/models")
                  .retrieve()
                  .toBodilessEntity()
                  .getStatusCode()
                  .value());
    } catch (RestClientResponseException e) {
      result = String.valueOf(e.getStatusCode().value());
    } catch (RuntimeException e) {
      result = rootCause(e).getClass().getSimpleName();
    }
    log.info(
        "model client warm-up status={} latencyMs={}",
        result,
        (System.nanoTime() - start) / 1_000_000);
  }

  @Override
  public boolean isEnabled() {
    return properties.isConfigured();
  }

  @Override
  public ResponsesOutcome send(ResponsesRequest request, Duration timeout) {
    Future<ResponsesOutcome> call = executor.submit(() -> post(request));
    try {
      return call.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
    } catch (TimeoutException e) {
      call.cancel(true);
      return new Failed(ModelFailure.TIMEOUT);
    } catch (InterruptedException e) {
      call.cancel(true);
      Thread.currentThread().interrupt();
      return new Failed(ModelFailure.OTHER);
    } catch (ExecutionException e) {
      log.warn("model call error type={}", e.getCause().getClass().getSimpleName());
      return new Failed(ModelFailure.OTHER);
    }
  }

  private ResponsesOutcome post(ResponsesRequest request) {
    ResponseBody body;
    try {
      body =
          http.post()
              .uri(properties.baseUrl() + "/responses")
              .header("Authorization", "Bearer " + properties.apiKey())
              .contentType(MediaType.APPLICATION_JSON)
              .body(requestBody(request))
              .retrieve()
              .body(ResponseBody.class);
    } catch (RestClientResponseException e) {
      // 본문에는 입력이 되울려 올 수 있어 상태 코드만 남긴다
      int status = e.getStatusCode().value();
      log.warn("model call http status={}", status);
      if (status == 429) {
        return new Failed(ModelFailure.TOO_MANY_REQUESTS);
      }
      return new Failed(status >= 500 ? ModelFailure.SERVER_ERROR : ModelFailure.OTHER);
    } catch (ResourceAccessException e) {
      log.warn("model call io error type={}", rootCause(e).getClass().getSimpleName());
      return new Failed(ModelFailure.OTHER);
    } catch (RestClientException e) {
      return new Failed(ModelFailure.PARSE_ERROR);
    }
    return toOutcome(body);
  }

  private Map<String, Object> requestBody(ResponsesRequest request) {
    Map<String, Object> format = new LinkedHashMap<>();
    format.put("type", "json_schema");
    format.put("name", request.schemaName());
    format.put("strict", true);
    format.put("schema", request.schema());
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("model", properties.model());
    body.put("instructions", request.instructions());
    body.put(
        "input",
        request.schemaName().equals("photo_items")
            ? List.of(
                Map.of(
                    "role",
                    "user",
                    "content",
                    List.of(Map.of("type", "input_image", "image_url", request.input()))))
            : request.input());
    String effort = request.reasoningEffort();
    // GPT-5 nano는 none을 지원하지 않는다. 다른 모델의 기존 설정은 유지한다.
    if ("destination_tags".equals(request.schemaName())
        && "none".equals(effort)
        && ("gpt-5-nano".equals(properties.model())
            || properties.model().startsWith("gpt-5-nano-"))) {
      effort = "minimal";
    }
    body.put("reasoning", Map.of("effort", effort));
    body.put("text", Map.of("format", format));
    body.put("store", false);
    body.put("max_output_tokens", request.maxOutputTokens());
    return body;
  }

  private static ResponsesOutcome toOutcome(ResponseBody body) {
    if (body == null) {
      return new Failed(ModelFailure.PARSE_ERROR);
    }
    Usage usage =
        body.usage() == null
            ? Usage.NONE
            : new Usage(orZero(body.usage().inputTokens()), orZero(body.usage().outputTokens()));
    if (!"completed".equals(body.status())) {
      return new Failed(
          "incomplete".equals(body.status()) ? ModelFailure.INCOMPLETE : ModelFailure.OTHER, usage);
    }
    for (Output output : orEmpty(body.output())) {
      if (!"message".equals(output.type())) {
        continue;
      }
      for (Content content : orEmpty(output.content())) {
        if ("refusal".equals(content.type())) {
          return new Failed(ModelFailure.REFUSAL, usage);
        }
        if ("output_text".equals(content.type()) && content.text() != null) {
          return new Completed(content.text(), usage);
        }
      }
    }
    return new Failed(ModelFailure.PARSE_ERROR, usage);
  }

  private static Throwable rootCause(Throwable e) {
    Throwable cause = e;
    while (cause.getCause() != null) {
      cause = cause.getCause();
    }
    return cause;
  }

  private static int orZero(Integer n) {
    return n == null ? 0 : n;
  }

  private static <T> List<T> orEmpty(List<T> list) {
    return list == null ? List.of() : list;
  }

  record ResponseBody(String status, List<Output> output, UsageBody usage) {}

  record Output(String type, List<Content> content) {}

  record Content(String type, String text) {}

  record UsageBody(
      @JsonProperty("input_tokens") Integer inputTokens,
      @JsonProperty("output_tokens") Integer outputTokens) {}
}
