package com.naneozim.item.api;

import com.naneozim.item.domain.ConditionValues;
import com.naneozim.item.domain.ConditionValues.ToolType;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;

/** openapi ItemConditions(S25). 모르는 값은 보내지 않거나 null이다. 요청과 응답에 함께 쓴다. */
public record ItemConditions(
    @Positive @Digits(integer = 6, fraction = 2) BigDecimal batteryWh,
    @Positive @Digits(integer = 6, fraction = 2) BigDecimal batteryMah,
    @Positive @Digits(integer = 6, fraction = 2) BigDecimal batteryVoltage,
    @Min(1) @Max(100_000) Integer containerMl,
    Boolean aerosol,
    @Positive @Digits(integer = 6, fraction = 2) BigDecimal bladeLengthCm,
    ToolType toolType,
    @Positive @Digits(integer = 6, fraction = 2) BigDecimal toolLengthCm) {

  /** body가 null이면(보내지 않음) null. */
  public static ConditionValues values(ItemConditions body) {
    return body == null
        ? null
        : new ConditionValues(
            body.batteryWh,
            body.batteryMah,
            body.batteryVoltage,
            body.containerMl,
            body.aerosol,
            body.bladeLengthCm,
            body.toolType,
            body.toolLengthCm);
  }

  public static ItemConditions of(ConditionValues v) {
    return v == null
        ? null
        : new ItemConditions(
            v.batteryWh(),
            v.batteryMah(),
            v.batteryVoltage(),
            v.containerMl(),
            v.aerosol(),
            v.bladeLengthCm(),
            v.toolType(),
            v.toolLengthCm());
  }
}
