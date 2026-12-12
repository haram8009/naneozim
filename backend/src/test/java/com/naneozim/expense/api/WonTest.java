package com.naneozim.expense.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.naneozim.common.error.ApiException;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

// 금액은 원 단위 정수만 받는다(NT40). DB 없이 돈다
class WonTest {

  @Test
  void 소수는_400이고_정수로_끝나는_소수점은_받는다() {
    assertThatThrownBy(() -> Won.of(new BigDecimal("1.5"))).isInstanceOf(ApiException.class);
    assertThat(Won.of(new BigDecimal("1000.0"))).isEqualTo(1000L);
    assertThat(Won.of(null)).isNull();
  }

  @Test
  void long을_넘는_값은_범위_밖으로_넘겨_서비스가_범위_문구로_거른다() {
    assertThat(Won.of(new BigDecimal("1e30"))).isEqualTo(Long.MAX_VALUE);
    assertThat(Won.of(new BigDecimal("-1e30"))).isEqualTo(Long.MIN_VALUE);
  }
}
