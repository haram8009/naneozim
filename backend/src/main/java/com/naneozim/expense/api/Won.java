package com.naneozim.expense.api;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import java.math.BigDecimal;

/** 금액은 원 단위 정수만 받는다(NT40). JSON 숫자를 Long으로 바로 받으면 1.5가 1로 잘리므로 BigDecimal로 받아 본다. */
final class Won {

  private Won() {}

  /** 소수면 400. long을 넘는 값은 범위 밖이라 서비스가 범위 문구로 거른다. */
  static Long of(BigDecimal value) {
    if (value == null) {
      return null;
    }
    if (value.stripTrailingZeros().scale() > 0) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    if (value.compareTo(BigDecimal.valueOf(Long.MAX_VALUE)) > 0) {
      return Long.MAX_VALUE;
    }
    if (value.compareTo(BigDecimal.valueOf(Long.MIN_VALUE)) < 0) {
      return Long.MIN_VALUE;
    }
    return value.longValueExact();
  }
}
