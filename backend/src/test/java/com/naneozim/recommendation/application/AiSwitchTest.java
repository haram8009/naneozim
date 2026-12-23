package com.naneozim.recommendation.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.recommendation.infra.OpenAiProperties;
import com.naneozim.support.FakeResponsesClient;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

// 화면에 알리는 켜짐 여부는 실제로 보낼 수 있는 설정과 같아야 한다(#528)
class AiSwitchTest {
  static final String DIRECT = "https://api.openai.com/v1";
  final FakeResponsesClient client = new FakeResponsesClient();

  AiSwitch with(String url, String model, boolean text, boolean photo) {
    var one = BigDecimal.ONE;
    var prices = new AiBudget.Prices("m", one, one, one, 1, text, photo, false, true);
    return new AiSwitch(prices, new OpenAiProperties(url, "k", model), client);
  }

  @Test
  void 항목마다_따로_켠다() {
    var textOnly = with(DIRECT, "m", true, false);
    assertThat(textOnly.text()).isTrue();
    assertThat(textOnly.photo()).isFalse();
    var photoOnly = with(DIRECT, "m", false, true);
    assertThat(photoOnly.text()).isFalse();
    assertThat(photoOnly.photo()).isTrue();
  }

  @Test
  void 보낼_수_없는_설정이면_꺼짐이다() {
    assertThat(with("https://gms.example/v1", "m", true, true).text()).isFalse();
    assertThat(with(DIRECT, "other", true, true).text()).isFalse();
    client.setEnabled(false);
    assertThat(with(DIRECT, "m", true, true).text()).isFalse();
    assertThat(with(DIRECT, "m", true, true).photo()).isFalse();
  }
}
