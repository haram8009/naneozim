package com.naneozim.baggage;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.baggage.domain.BagRemaining;
import com.naneozim.baggage.domain.BaggageValues;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

// 가방 남은 정도(S18): (허용량 − 가방 무게 − 짐 합계) ÷ 허용량, 소수점 버림, 넘으면 0
class BagRemainingTest {

  @Test
  @DisplayName("NT59 위탁 15kg에 위탁 짐 3.8kg이면 74%, 위탁 3kg이면 0%")
  void 위탁_기준으로_소수점을_버리고_넘으면_0이다() {
    assertThat(BagRemaining.percent(allowance(7_000, 15_000, 0), 0, 3_800)).isEqualTo(74);
    assertThat(BagRemaining.percent(allowance(7_000, 3_000, 0), 0, 3_800)).isEqualTo(0);
  }

  @Test
  void 가방_무게는_위탁_합계에_더한다() {
    assertThat(BagRemaining.percent(allowance(7_000, 10_000, 2_000), 0, 3_000)).isEqualTo(50);
  }

  @Test
  @DisplayName("NT61 위탁 0kg이면 기내 7kg 기준으로 기내 짐 0.7kg에 90%")
  void 위탁이_0이면_기내_기준이고_가방_무게를_기내에_더한다() {
    assertThat(BagRemaining.percent(allowance(7_000, 0, 0), 700, 0)).isEqualTo(90);
    assertThat(BagRemaining.percent(allowance(10_000, 0, 1_000), 1_000, 0)).isEqualTo(80);
  }

  @Test
  @DisplayName("NT67 기내와 위탁이 모두 0kg이면 막대가 없다")
  void 둘_다_0이면_null이다() {
    assertThat(BagRemaining.percent(allowance(0, 0, 0), 0, 0)).isNull();
  }

  @Test
  @DisplayName("NT60·NT61 항공편 없음이나 허용량을 정하지 않으면 막대가 없다")
  void 항공편_없음이나_허용량_없음이면_null이다() {
    assertThat(BagRemaining.percent(BaggageValues.noFlight(0), 0, 0)).isNull();
    assertThat(BagRemaining.percent(null, 0, 0)).isNull();
  }

  @Test
  void 합계가_int_최댓값이어도_가방_무게를_더하다_넘치지_않고_0이다() {
    assertThat(BagRemaining.percent(allowance(7_000, 15_000, 100_000), 0, Integer.MAX_VALUE))
        .isEqualTo(0);
    assertThat(BagRemaining.percent(allowance(7_000, 0, 100_000), Integer.MAX_VALUE, 0))
        .isEqualTo(0);
  }

  private static BaggageValues allowance(int cabin, int checked, int bag) {
    return BaggageValues.flight(cabin, checked, bag);
  }
}
