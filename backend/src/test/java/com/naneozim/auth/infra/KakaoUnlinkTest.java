package com.naneozim.auth.infra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.web.client.RestClient;

// 가짜 카카오 서버로 연결 해제 요청과 실패 처리를 본다(#468). 실제 카카오는 부르지 않는다
@ExtendWith(OutputCaptureExtension.class)
class KakaoUnlinkTest {

  private static final long USER_ID = 4_680_000_001L;
  private static final String KEY = "fixture-admin-key";
  // 느린 CI에서도 넘지 않게 넉넉히 둔다. 짧은 시간은 시간 초과를 보는 테스트만 쓴다(#546)
  private static final Duration TIMEOUT = Duration.ofSeconds(30);
  private static final Duration SHORT_TIMEOUT = Duration.ofMillis(500);

  private final List<Received> requests = new CopyOnWriteArrayList<>();
  private final CountDownLatch finished = new CountDownLatch(1);
  private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
  private HttpServer server;
  private int status = 200;
  private String body = "{\"id\":" + USER_ID + "}";
  private boolean stallHeaders;
  private boolean stallBody;

  record Received(String method, String path, String auth, String contentType, String body) {}

  @BeforeEach
  void startServer() throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.setExecutor(executor);
    server.createContext(
        "/",
        exchange -> {
          try (exchange) {
            requests.add(
                new Received(
                    exchange.getRequestMethod(),
                    exchange.getRequestURI().toString(),
                    exchange.getRequestHeaders().getFirst("Authorization"),
                    exchange.getRequestHeaders().getFirst("Content-Type"),
                    new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
            if (stallHeaders) {
              await();
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json;charset=UTF-8");
            exchange.sendResponseHeaders(status, bytes.length);
            if (stallBody) {
              exchange.getResponseBody().write(bytes, 0, 1);
              exchange.getResponseBody().flush();
              await();
            }
            exchange.getResponseBody().write(bytes);
          }
        });
    server.start();
  }

  @AfterEach
  void stopServer() {
    finished.countDown();
    server.stop(0);
    executor.shutdownNow();
  }

  @Test
  void 어드민_키로_회원번호의_연결_해제를_부른다() {
    client(KEY).unlink(USER_ID);

    assertThat(requests).hasSize(1);
    Received request = requests.getFirst();
    assertThat(request.method()).isEqualTo("POST");
    assertThat(request.path()).isEqualTo("/v1/user/unlink");
    assertThat(request.auth()).isEqualTo("KakaoAK " + KEY);
    assertThat(request.contentType()).startsWith("application/x-www-form-urlencoded");
    assertThat(request.body()).isEqualTo("target_id_type=user_id&target_id=" + USER_ID);
  }

  @ParameterizedTest
  @ValueSource(ints = {-101, -103})
  void 연결되지_않았거나_없는_계정이면_성공으로_본다(int code) {
    respond(400, error(code));

    assertThatCode(() -> client(KEY).unlink(USER_ID)).doesNotThrowAnyException();
    assertThat(requests).hasSize(1);
  }

  @ParameterizedTest
  @CsvSource({"400,-2", "400,-10", "401,-401", "403,-3", "500,-1", "503,-9798", "500,-101"})
  void 그_밖의_오류는_실패로_알리고_번호와_키를_남기지_않는다(int status, int code, CapturedOutput output) {
    respond(status, error(code));

    KakaoUnlinkException e = failure(client(KEY));

    assertThat(e).hasMessageContaining("status=" + status).hasMessageContaining("code=" + code);
    assertThat(output).contains("status=" + status).contains("code=" + code);
    assertNoSecrets(e, output);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "<html>점검 중</html>", "{\"code\":\"-101x\"}", "[]"})
  void 오류_본문을_읽지_못해도_실패로_알린다(String broken) {
    respond(400, broken);

    assertThat(failure(client(KEY))).hasMessageContaining("status=400");
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "{}", "{\"id\":1}", "<html></html>"})
  void 성공_응답에_그_회원번호가_없으면_실패로_알린다(String broken) {
    respond(200, broken);

    assertThat(failure(client(KEY))).isNotNull();
  }

  @Test
  void 응답이_오지_않으면_시간_초과로_실패한다(CapturedOutput output) {
    stallHeaders = true;

    assertTimesOut(output);
  }

  @Test
  void 응답_본문이_도중에_멈춰도_시간_초과로_실패한다(CapturedOutput output) {
    stallBody = true;

    assertTimesOut(output);
  }

  @Test
  void 카카오에_연결하지_못하면_실패로_알린다(CapturedOutput output) {
    KakaoHttpClient client = client(KEY);
    server.stop(0);

    assertNoSecrets(failure(client), output);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", " "})
  void 키가_비면_카카오를_부르지_않고_실패한다(String empty) {
    assertThat(failure(client(empty))).hasMessageContaining("KAKAO_ADMIN_KEY");
    assertThat(requests).isEmpty();
  }

  @Test
  void 키에_쓸_수_없는_글자가_있어도_키를_남기지_않고_실패한다(CapturedOutput output) {
    assertNoSecrets(failure(client(KEY + "\nx")), output);
    assertThat(requests).isEmpty();
  }

  @Test
  void 설정을_문자열로_찍어도_비밀_값이_나오지_않는다() {
    assertThat(new KakaoProperties("id", "fixture-client-secret", "uri", KEY).toString())
        .contains("id", "uri")
        .doesNotContain(KEY)
        .doesNotContain("fixture-client-secret");
  }

  private void assertTimesOut(CapturedOutput output) {
    long start = System.nanoTime();
    KakaoUnlinkException e = failure(client(KEY, SHORT_TIMEOUT));

    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(5));
    assertNoSecrets(e, output);
  }

  private static void assertNoSecrets(KakaoUnlinkException e, CapturedOutput output) {
    // 원인 예외에는 응답 본문이 실릴 수 있어 붙이지 않는다
    assertThat(e).hasNoCause();
    assertThat(e.getMessage() + output.getAll())
        .contains("카카오 연결 해제 실패")
        .doesNotContain(KEY)
        .doesNotContain(String.valueOf(USER_ID));
  }

  private static KakaoUnlinkException failure(KakaoHttpClient client) {
    KakaoUnlinkException e =
        catchThrowableOfType(KakaoUnlinkException.class, () -> client.unlink(USER_ID));
    assertThat(e).as("연결 해제 실패").isNotNull();
    return e;
  }

  private KakaoHttpClient client(String key) {
    return client(key, TIMEOUT);
  }

  private KakaoHttpClient client(String key, Duration timeout) {
    return new KakaoHttpClient(
        new KakaoProperties("id", "", "uri", key),
        RestClient.builder(),
        "http://127.0.0.1:" + server.getAddress().getPort() + "/v1/user/unlink",
        timeout);
  }

  private void respond(int status, String body) {
    this.status = status;
    this.body = body;
  }

  // 카카오는 오류 메시지에 앱 키를 되돌려 주기도 한다. 번호까지 넣어 새지 않는지 본다
  private static String error(int code) {
    return "{\"msg\":\"app_key(%s) user(%d)\",\"code\":%d}".formatted(KEY, USER_ID, code);
  }

  private void await() {
    try {
      finished.await();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
