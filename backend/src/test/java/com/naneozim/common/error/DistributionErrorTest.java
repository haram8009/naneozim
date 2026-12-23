package com.naneozim.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class DistributionErrorTest {
  @Test
  void 분배_조건이_바뀌면_충돌로_알린다() {
    assertThat(ErrorCodes.status(ErrorCode.DISTRIBUTION_CONFLICT)).isEqualTo(HttpStatus.CONFLICT);
    assertThat(ErrorCodes.defaultMessage(ErrorCode.DISTRIBUTION_CONFLICT))
        .isEqualTo("분배할 짐이나 조건이 바뀌었어요. 다시 계산해 주세요.");
  }

  @Test
  void 미리보기_만료는_충돌과_구분한다() {
    assertThat(ErrorCodes.status(ErrorCode.DISTRIBUTION_EXPIRED)).isEqualTo(HttpStatus.GONE);
    assertThat(ErrorCodes.defaultMessage(ErrorCode.DISTRIBUTION_EXPIRED))
        .isEqualTo("분배안이 만료됐어요. 다시 계산해 주세요.");
  }
}
