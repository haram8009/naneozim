package com.naneozim.feedback.infra;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class FeedbackDiscordTest {
  static final String URL = "https://discord.com/api/webhooks/123/test-token";
  final RestClient.Builder builder = RestClient.builder();
  final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

  @Test
  void 건수만_전송하고_저장_확인을_요청한다() {
    server
        .expect(requestTo(URL + "?wait=true"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(
            content()
                .json(
                    """
          {"content":"긴급 P0 의견 2건","allowed_mentions":{"parse":[]}}
          """,
                    JsonCompareMode.STRICT))
        .andRespond(withSuccess());
    FeedbackDiscord.send(builder.build(), URL, "긴급 P0 의견 2건");
    server.verify();
  }

  @Test
  void 외부_오류에_주소와_응답을_남기지_않는다() {
    server.expect(requestTo(URL + "?wait=true")).andRespond(withServerError().body("secret"));
    assertThatThrownBy(() -> FeedbackDiscord.send(builder.build(), URL, "긴급 P0 의견 1건"))
        .isInstanceOf(IllegalStateException.class)
        .hasNoCause()
        .hasMessageNotContaining("test-token")
        .hasMessageNotContaining("secret");
    server.verify();
  }

  @Test
  void 다른_사이트에_전송하지_않는다() {
    assertThatThrownBy(
            () ->
                FeedbackDiscord.send(
                    builder.build(), URL.replace("discord.com", "discord.com.invalid"), "1"))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
