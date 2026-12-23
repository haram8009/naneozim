package com.naneozim.recommendation.infra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.naneozim.recommendation.application.Attempt;
import com.naneozim.recommendation.infra.ResponsesOutcome.Completed;
import com.naneozim.recommendation.infra.ResponsesOutcome.Failed;
import com.naneozim.recommendation.infra.ResponsesOutcome.Usage;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

// T05 외부 호출: GMS를 거친 Responses API 요청 형식과 실패 구분(ai-packing.md 3장, ADR 0008)
@ExtendWith(OutputCaptureExtension.class)
class OpenAiResponsesClientTest {

  static final String BASE_URL = "https://gms.example/gmsapi/api.openai.com/v1";
  static final String KEY = "sk-test-secret-key";
  static final Duration TIMEOUT = Duration.ofSeconds(4);
  static final ResponsesRequest REQUEST =
      new ResponsesRequest(
          "지시문",
          "목적지: 오키나와 / 국내·국제: 국제 / 출발 월: 6",
          "destination_tags",
          Map.of("type", "object", "properties", Map.of("known", Map.of("type", "boolean"))),
          500);

  MockRestServiceServer server;
  OpenAiResponsesClient client;

  @BeforeEach
  void setUp() {
    RestClient.Builder builder = RestClient.builder();
    server = MockRestServiceServer.bindTo(builder).build();
    client =
        new OpenAiResponsesClient(new OpenAiProperties(BASE_URL, KEY, "gpt-test"), builder.build());
  }

  @Test
  void gpt_5_nano의_여행지_태그는_minimal로_요청한다() {
    RestClient.Builder builder = RestClient.builder();
    var mock = MockRestServiceServer.bindTo(builder).build();
    var nano =
        new OpenAiResponsesClient(
            new OpenAiProperties(BASE_URL, KEY, "gpt-5-nano"), builder.build());
    mock.expect(requestTo(BASE_URL + "/responses"))
        .andExpect(jsonPath("$.reasoning.effort").value("minimal"))
        .andRespond(withSuccess(completed("{}"), MediaType.APPLICATION_JSON));
    nano.send(REQUEST, TIMEOUT);
    mock.verify();
  }

  static String completed(String outputText) {
    return """
        {"status":"completed",
         "output":[
           {"type":"reasoning","summary":[]},
           {"type":"message","content":[{"type":"output_text","text":%s}]}],
         "usage":{"input_tokens":120,"output_tokens":15}}
        """
        .formatted(quote(outputText));
  }

  static String quote(String s) {
    return "\"" + s.replace("\"", "\\\"") + "\"";
  }

  @Test
  void 모델_strict_스키마_store_false를_담아_Bearer_키로_responses에_보낸다() {
    server
        .expect(requestTo(BASE_URL + "/responses"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("Authorization", "Bearer " + KEY))
        .andExpect(jsonPath("$.model").value("gpt-test"))
        .andExpect(jsonPath("$.instructions").value("지시문"))
        .andExpect(jsonPath("$.input").value(REQUEST.input()))
        .andExpect(jsonPath("$.store").value(false))
        .andExpect(jsonPath("$.reasoning.effort").value("none"))
        .andExpect(jsonPath("$.max_output_tokens").value(500))
        .andExpect(jsonPath("$.text.format.type").value("json_schema"))
        .andExpect(jsonPath("$.text.format.name").value("destination_tags"))
        .andExpect(jsonPath("$.text.format.strict").value(true))
        .andExpect(jsonPath("$.text.format.schema.type").value("object"))
        .andRespond(withSuccess(completed("{\"known\":true}"), MediaType.APPLICATION_JSON));

    ResponsesOutcome outcome = client.send(REQUEST, TIMEOUT);

    server.verify();
    assertThat(outcome).isEqualTo(new Completed("{\"known\":true}", new Usage(120, 15)));
  }

  @Test
  void reasoning을_정한_요청은_그_값을_보낸다() {
    ResponsesRequest reasoned =
        new ResponsesRequest(
            REQUEST.instructions(),
            REQUEST.input(),
            REQUEST.schemaName(),
            REQUEST.schema(),
            REQUEST.maxOutputTokens(),
            "medium");
    server
        .expect(requestTo(BASE_URL + "/responses"))
        .andExpect(jsonPath("$.reasoning.effort").value("medium"))
        .andRespond(withSuccess(completed("{\"known\":true}"), MediaType.APPLICATION_JSON));

    client.send(reasoned, TIMEOUT);

    server.verify();
  }

  @Test
  void 거절이면_REFUSAL() {
    respond(
        """
        {"status":"completed","output":[{"type":"message","content":[{"type":"refusal","refusal":"안 돼요"}]}],
         "usage":{"input_tokens":100,"output_tokens":3}}
        """);

    assertThat(client.send(REQUEST, TIMEOUT))
        .isEqualTo(new Failed(ModelFailure.REFUSAL, new Usage(100, 3)));
  }

  @Test
  void status가_incomplete면_잘림으로_본다() {
    respond(
        """
        {"status":"incomplete","incomplete_details":{"reason":"max_output_tokens"},
         "output":[{"type":"message","content":[{"type":"output_text","text":"{\\"known\\":tr"}]}],
         "usage":{"input_tokens":100,"output_tokens":500}}
        """);

    assertThat(client.send(REQUEST, TIMEOUT))
        .isEqualTo(new Failed(ModelFailure.INCOMPLETE, new Usage(100, 500)));
  }

  @Test
  void completed인데_output_text가_없으면_파싱_실패() {
    respond("{\"status\":\"completed\",\"output\":[{\"type\":\"reasoning\"}]}");

    assertThat(failureOf(client.send(REQUEST, TIMEOUT))).isEqualTo(ModelFailure.PARSE_ERROR);
  }

  @Test
  void 응답_본문이_JSON이_아니면_파싱_실패() {
    respond("<html>gateway</html>");

    assertThat(failureOf(client.send(REQUEST, TIMEOUT))).isEqualTo(ModelFailure.PARSE_ERROR);
  }

  @Test
  void 상태_코드로_429_5xx_그밖을_나눈다() {
    for (var c :
        List.of(
            Map.entry(HttpStatus.TOO_MANY_REQUESTS, ModelFailure.TOO_MANY_REQUESTS),
            Map.entry(HttpStatus.SERVICE_UNAVAILABLE, ModelFailure.SERVER_ERROR),
            Map.entry(HttpStatus.INTERNAL_SERVER_ERROR, ModelFailure.SERVER_ERROR),
            Map.entry(HttpStatus.BAD_REQUEST, ModelFailure.OTHER),
            Map.entry(HttpStatus.UNAUTHORIZED, ModelFailure.OTHER))) {
      server.reset();
      server.expect(requestTo(BASE_URL + "/responses")).andRespond(withStatus(c.getKey()));

      assertThat(failureOf(client.send(REQUEST, TIMEOUT)))
          .as(c.getKey().toString())
          .isEqualTo(c.getValue());
    }
  }

  @Test
  void 정한_시간_안에_끝나지_않으면_기다리지_않고_TIMEOUT() {
    server
        .expect(requestTo(BASE_URL + "/responses"))
        .andRespond(
            request -> {
              try {
                Thread.sleep(3_000);
              } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
              }
              return withSuccess(completed("{}"), MediaType.APPLICATION_JSON)
                  .createResponse(request);
            });

    long start = System.nanoTime();
    ResponsesOutcome outcome = client.send(REQUEST, Duration.ofMillis(200));
    long elapsedMs = (System.nanoTime() - start) / 1_000_000;

    assertThat(failureOf(outcome)).isEqualTo(ModelFailure.TIMEOUT);
    assertThat(elapsedMs).isLessThan(1_500);
  }

  // 읽기 제한이 호출의 시간 제한보다 짧으면 일괄(15초)과 사진(20초)이 먼저 끊긴다
  @ParameterizedTest
  @EnumSource(Attempt.class)
  void 연결의_읽기_제한은_호출의_시간_제한보다_짧지_않다(Attempt attempt) {
    assertThat(OpenAiResponsesClient.MAX_WAIT).isGreaterThanOrEqualTo(attempt.timeout());
  }

  @Test
  void 키나_모델이_비면_꺼져_있다() {
    RestClient builder = RestClient.create();
    assertThat(client.isEnabled()).isTrue();
    assertThat(
            new OpenAiResponsesClient(new OpenAiProperties(BASE_URL, "", "m"), builder).isEnabled())
        .isFalse();
    assertThat(
            new OpenAiResponsesClient(new OpenAiProperties(BASE_URL, KEY, " "), builder)
                .isEnabled())
        .isFalse();
  }

  @Test
  void 설정을_문자열로_찍어도_키가_나오지_않는다() {
    assertThat(new OpenAiProperties(BASE_URL, KEY, "gpt-test").toString())
        .doesNotContain(KEY)
        .contains("gpt-test");
  }

  @Test
  void 실패해도_로그에_키와_응답_본문을_남기지_않는다(CapturedOutput output) {
    server
        .expect(requestTo(BASE_URL + "/responses"))
        .andRespond(
            withStatus(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"error\":{\"message\":\"echo " + KEY + " 오키나와\"}}"));

    client.send(REQUEST, TIMEOUT);

    assertThat(output).contains("400");
    assertThat(output).doesNotContain(KEY).doesNotContain("오키나와");
  }

  // #329: 앱을 띄운 뒤 첫 호출은 JVM의 HTTPS 준비(클래스 로딩, TLS 초기화)로 0.4~1.2초 더 걸려 4초 제한에 걸렸다
  @Test
  void 켜져_있으면_키_없이_models에_GET을_한_번_보내_연결을_미리_준비한다() {
    server
        .expect(requestTo(BASE_URL + "/models"))
        .andExpect(method(HttpMethod.GET))
        .andExpect(headerDoesNotExist("Authorization"))
        .andRespond(withStatus(HttpStatus.UNAUTHORIZED));

    client.warmUp();

    server.verify();
  }

  @Test
  void 꺼져_있으면_미리_연결하지_않는다() {
    RestClient.Builder builder = RestClient.builder();
    MockRestServiceServer offServer = MockRestServiceServer.bindTo(builder).build();
    OpenAiResponsesClient off =
        new OpenAiResponsesClient(new OpenAiProperties(BASE_URL, "", "gpt-test"), builder.build());

    off.warmUp();

    offServer.verify();
  }

  @Test
  void 미리_연결이_실패해도_던지지_않고_상태만_남긴다(CapturedOutput output) {
    server
        .expect(requestTo(BASE_URL + "/models"))
        .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR).body("echo " + KEY));

    client.warmUp();

    server.verify();
    assertThat(output).contains("model client warm-up").contains("500").doesNotContain(KEY);
  }

  private void respond(String body) {
    server
        .expect(requestTo(BASE_URL + "/responses"))
        .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
  }

  private static ModelFailure failureOf(ResponsesOutcome outcome) {
    assertThat(outcome).isInstanceOf(Failed.class);
    return ((Failed) outcome).failure();
  }
}
