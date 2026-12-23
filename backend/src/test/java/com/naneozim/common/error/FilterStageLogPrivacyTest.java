package com.naneozim.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.support.TestcontainersConfiguration;
import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

// 컨트롤러에 닿기 전의 오류는 Tomcat이 메시지와 스택을 그대로 남긴다. 거기에도 입력값이 없어야 한다(#774)
// MockMvc에는 Tomcat이 없어 실제 서버를 띄우고, HTTP 클라이언트가 고쳐 보내지 않게 소켓으로 쓴다
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"management.server.port=0", "packing.rules.refresh-cron=-"})
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class FilterStageLogPrivacyTest {

  private static final String SECRET = "SECRET-774";

  @LocalServerPort int port;
  @Autowired JdbcTemplate jdbc;

  @ParameterizedTest
  @ValueSource(
      strings = {
        "GET /api/invites/SECRET-774{} HTTP/1.1\r\nHost: localhost\r\n",
        "GET /api/invites/SECRET-774%zz HTTP/1.1\r\nHost: localhost\r\n",
        "GET /api/auth/kakao/callback?code=SECRET-774%zz HTTP/1.1\r\nHost: localhost\r\n",
        "GET /api/me HTTP/1.1\r\nHost: SECRET-774{}\r\n",
        "GET /api/me HTTP/1.1\r\nHost: localhost\r\nX-Bad(: SECRET-774\r\n",
        "GET /api/me HTTP/1.1\r\nHost: localhost\r\nCookie: SESSION=SECRET-774\"q; b=SECRET-774 x\r\n",
      })
  void 잘못된_요청의_내용을_남기지_않는다(String request, CapturedOutput output) throws Exception {
    assertThat(send(request)).startsWith("HTTP/1.1 ");

    assertThat(output.getAll()).doesNotContain(SECRET);
  }

  @Test
  void 세션을_저장하지_못해도_세션_값과_주소를_남기지_않는다(CapturedOutput output) throws Exception {
    jdbc.execute(
        "alter table spring_session add constraint fail_774 check (session_id = 'x') not valid");
    try {
      assertThat(
              send(
                  "GET /api/auth/kakao/login?redirect=/invites/SECRET-774 HTTP/1.1\r\n"
                      + "Host: localhost\r\n"))
          .startsWith("HTTP/1.1 500");
    } finally {
      jdbc.execute("alter table spring_session drop constraint fail_774");
    }

    // 오류는 남되 넣으려던 행(Detail)과 요청 주소는 없다
    assertThat(output.getAll())
        .contains("fail_774")
        .doesNotContain("Detail:", "Failing row")
        .doesNotContain(SECRET);
  }

  private String send(String request) throws IOException {
    try (Socket socket = new Socket("127.0.0.1", port)) {
      socket.setSoTimeout(10_000);
      socket
          .getOutputStream()
          .write((request + "Connection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
      return new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    }
  }
}
