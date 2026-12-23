package com.naneozim.feedback.infra;

import com.naneozim.feedback.application.DailySummary;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
@ConditionalOnProperty(name = "naneozim.feedback.discord-enabled", havingValue = "true")
class FeedbackDiscord {
  private final DailySummary summary;

  FeedbackDiscord(
      JdbcTemplate jdbc,
      TransactionTemplate tx,
      @Value("${FEEDBACK_DISCORD_WEBHOOK_URL:}") String url) {
    validate(url);
    Duration timeout = Duration.ofSeconds(4);
    var factory =
        new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(timeout).build());
    factory.setReadTimeout(timeout);
    var http = RestClient.builder().requestFactory(factory).build();
    summary = new DailySummary(jdbc, tx, text -> send(http, url, text));
  }

  @Scheduled(fixedDelay = 10000)
  void run() {
    summary.run(Instant.now());
  }

  private static void validate(String url) {
    if (!url.matches("https://discord[.]com/api/webhooks/[0-9]+/[a-zA-Z0-9._-]+")) {
      throw new IllegalArgumentException("의견 알림 웹후크 설정을 확인하세요.");
    }
  }

  static void send(RestClient http, String url, String text) {
    validate(url);
    try {
      var response =
          http.post()
              .uri(url + "?wait=true")
              .body(Map.of("content", text, "allowed_mentions", Map.of("parse", List.of())))
              .retrieve()
              .toBodilessEntity();
      if (response.getStatusCode().value() == 200) return;
    } catch (RestClientException ignored) {
      // 주소에 토큰이 들어 있으므로 예외나 응답 본문을 전달하지 않는다.
    }
    throw new IllegalStateException("의견 알림을 전송하지 못했습니다.");
  }
}
