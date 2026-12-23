package com.naneozim.auth.infra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.naneozim.support.FakeKakaoClient;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.Sessions;
import com.naneozim.support.TripFixtures;
import com.sun.net.httpserver.HttpServer;
import jakarta.servlet.http.Cookie;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.client.RestClient;

/**
 * 실제 연결 해제 호출({@link KakaoHttpClient})을 내 컴퓨터의 가짜 카카오 서버에 물려 회원 탈퇴를 부른다(#470). 실제 카카오와 키는 쓰지 않는다.
 */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class WithdrawKakaoFailureTest {

  private static final AtomicLong KAKAO_IDS = new AtomicLong(4_750_000_000L);
  private static final String KEY = "synthetic-withdraw-key";
  // 느린 CI에서도 넘지 않게 넉넉히 둔다. 짧은 시간은 시간 초과를 보는 테스트만 쓴다(#546)
  private static final Duration TIMEOUT = Duration.ofSeconds(30);
  // 시간 초과 테스트는 요청이 서버에 닿은 것(calls)도 보므로 그 전에 끊기지 않을 만큼은 둔다
  private static final Duration SHORT_TIMEOUT = Duration.ofSeconds(2);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired FakeKakaoClient fake;
  @Autowired KakaoHttpClient configured;

  private final CountDownLatch finished = new CountDownLatch(1);
  private final ExecutorService executor = Executors.newCachedThreadPool();
  private final AtomicInteger calls = new AtomicInteger();
  private volatile int status;
  private volatile String body;
  private volatile boolean stall;
  HttpServer server;

  long kakaoId;
  Cookie session;
  long member;

  @BeforeEach
  void setUp() throws Exception {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.setExecutor(executor);
    server.createContext(
        "/",
        exchange -> {
          try (exchange) {
            calls.incrementAndGet();
            if (stall) {
              finished.await();
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          }
        });
    server.start();
    fake.onUnlink(client(TIMEOUT)::unlink);

    kakaoId = KAKAO_IDS.incrementAndGet();
    session = Sessions.login(mvc, kakaoId);
    TripFixtures fixtures = new TripFixtures(jdbc);
    long trip = fixtures.trip();
    member = fixtures.member(trip, fixtures.user(kakaoId), "민지", null);
    jdbc.update("update trip set host_member_id = ? where id = ?", member, trip);
  }

  @AfterEach
  void tearDown() {
    fake.reset();
    finished.countDown();
    server.stop(0);
    executor.shutdownNow();
  }

  @ParameterizedTest
  @CsvSource({"500,-1", "503,-9798", "401,-401"})
  @DisplayName("NT115 카카오가 5xx나 401이면 500이고 아무것도 바뀌지 않는다")
  void 카카오가_거절하면_그대로다(int kakaoStatus, int code, CapturedOutput output) throws Exception {
    respond(kakaoStatus, "{\"msg\":\"no\",\"code\":" + code + "}");

    expectUnchanged(withdraw());

    assertThat(calls).hasValue(1);
    assertThat(output).doesNotContain(KEY).doesNotContain(String.valueOf(kakaoId));
  }

  @Test
  @DisplayName("NT115 카카오가 시간 초과면 500이고 아무것도 바뀌지 않는다")
  void 카카오가_답하지_않으면_그대로다() throws Exception {
    stall = true;
    fake.onUnlink(client(SHORT_TIMEOUT)::unlink);

    expectUnchanged(withdraw());

    assertThat(calls).hasValue(1);
  }

  @ParameterizedTest
  @ValueSource(ints = {-101, -103})
  @DisplayName("NT115 끊을 연결이 없다고 답하면 탈퇴된다")
  void 끊을_연결이_없으면_탈퇴된다(int code) throws Exception {
    respond(400, "{\"msg\":\"no\",\"code\":" + code + "}");

    withdraw().andExpect(status().isNoContent());

    assertThat(accounts()).isZero();
  }

  @Test
  void 어드민_키가_없으면_무엇도_지우지_않고_실패한다(CapturedOutput output) throws Exception {
    // 운영에 KAKAO_ADMIN_KEY가 없을 때와 같은 설정의 빈
    fake.onUnlink(configured::unlink);

    expectUnchanged(withdraw());

    assertThat(calls).hasValue(0);
    assertThat(output).contains("KAKAO_ADMIN_KEY가 비어 있다");
  }

  private void expectUnchanged(ResultActions result) throws Exception {
    result
        .andExpect(status().isInternalServerError())
        .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
        .andExpect(jsonPath("$.message").value("탈퇴하지 못했어요. 잠시 뒤 다시 시도해 주세요."));
    assertThat(accounts()).isEqualTo(1);
    assertThat(jdbc.queryForMap("select * from member where id = ?", member))
        .containsEntry("name", "민지")
        .containsEntry("left_at", null)
        .containsEntry("withdrawn_at", null);
    mvc.perform(get("/me").cookie(session)).andExpect(status().isOk());
  }

  private ResultActions withdraw() throws Exception {
    return mvc.perform(delete("/me").cookie(session).with(csrf()));
  }

  private long accounts() {
    return jdbc.queryForObject(
        "select count(*) from app_user where kakao_user_id = ?", Long.class, kakaoId);
  }

  private void respond(int status, String body) {
    this.status = status;
    this.body = body;
  }

  private KakaoHttpClient client(Duration timeout) {
    return new KakaoHttpClient(
        new KakaoProperties("client", null, "http://localhost/callback", KEY),
        RestClient.builder(),
        "http://localhost:" + server.getAddress().getPort() + "/v1/user/unlink",
        timeout);
  }
}
