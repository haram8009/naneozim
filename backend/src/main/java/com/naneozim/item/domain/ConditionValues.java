package com.naneozim.item.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 짐별 추가 조건(GLOSSARY·openapi ItemConditions, S25). 모르는 값은 null이다. 짐 행에 JSON으로 둔다. 어떤 값을 보는지는 반입 규칙이
 * 정하고, 규칙이 보지 않는 값은 판정에 쓰지 않는다.
 *
 * @param containerMl 용기에 적힌 1개의 전체 용량
 */
public record ConditionValues(
    BigDecimal batteryWh,
    BigDecimal batteryMah,
    BigDecimal batteryVoltage,
    Integer containerMl,
    Boolean aerosol,
    BigDecimal bladeLengthCm,
    ToolType toolType,
    BigDecimal toolLengthCm) {

  public static final ConditionValues NONE =
      new ConditionValues(null, null, null, null, null, null, null, null);

  private static final BigDecimal THOUSAND = BigDecimal.valueOf(1000);

  public enum ToolType {
    DRIVER,
    OTHER
  }

  /** 100과 100.0을 같은 값으로 본다(재전송 비교). */
  public ConditionValues {
    batteryWh = plain(batteryWh);
    batteryMah = plain(batteryMah);
    batteryVoltage = plain(batteryVoltage);
    bladeLengthCm = plain(bladeLengthCm);
    toolLengthCm = plain(toolLengthCm);
  }

  /** 적힌 Wh가 앞선다. 없으면 mAh × V ÷ 1000. 전압을 모르면 추측하지 않고 null이다. */
  public BigDecimal wattHours() {
    if (batteryWh != null || batteryMah == null || batteryVoltage == null) {
      return batteryWh;
    }
    return batteryMah.multiply(batteryVoltage).divide(THOUSAND, 6, RoundingMode.HALF_UP);
  }

  /** 아는 값이 없으면 null(저장하지 않는다). */
  public ConditionValues orNull() {
    return equals(NONE) ? null : this;
  }

  private static BigDecimal plain(BigDecimal value) {
    // 지수가 큰 값을 풀어 쓰면 메모리를 다 쓴다. 그런 값은 입력 검사가 거른다
    if (value == null || Math.abs((long) value.scale()) > 20) {
      return value;
    }
    return new BigDecimal(value.stripTrailingZeros().toPlainString());
  }
}
