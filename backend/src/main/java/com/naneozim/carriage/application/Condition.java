package com.naneozim.carriage.application;

import com.naneozim.carriage.application.Verdict.CarriageReason;
import com.naneozim.carriage.application.Verdict.CarriageReasonCode;
import com.naneozim.item.domain.ConditionValues;
import com.naneozim.item.domain.ConditionValues.ToolType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 반입 규칙 하나에 붙는 조건의 기준(carriage_rule_condition, S25). 경계값은 허용이고 넘어야 벗어난다. 넘기는 values는 아는 조건이 없으면
 * null이다.
 *
 * @param kind 이 종류로 입력했을 때만 본다. null이면 늘 본다
 * @param max 넘으면 이 위치에 실을 수 없다. null이면 합계만 본다
 * @param reviewOver 넘으면 항공사 승인이 필요하다
 * @param totalKey 같은 키의 내 짐 용량을 합쳐 maxTotalMl과 견준다. null이면 합치지 않는다
 */
record Condition(
    ConditionField input,
    Kind kind,
    BigDecimal max,
    BigDecimal reviewOver,
    String totalKey,
    Integer maxTotalMl,
    String note,
    String sourceUrl,
    LocalDate effectiveDate) {

  enum Kind {
    AEROSOL,
    DRIVER,
    OTHER
  }

  boolean appliesTo(ConditionValues values) {
    return switch (kind) {
      case null -> true;
      case AEROSOL -> values != null && Boolean.TRUE.equals(values.aerosol());
      case DRIVER -> values != null && values.toolType() == ToolType.DRIVER;
      case OTHER -> values != null && values.toolType() == ToolType.OTHER;
    };
  }

  boolean exceeded(ConditionValues values) {
    BigDecimal value = value(values);
    return max != null && value != null && value.compareTo(max) > 0;
  }

  boolean needsApproval(ConditionValues values) {
    BigDecimal value = value(values);
    return reviewOver != null
        && value != null
        && value.compareTo(reviewOver) > 0
        && !exceeded(values);
  }

  /** 판정에 필요한 값을 모르는지. */
  boolean missing(ConditionValues values) {
    return !missingFields(values).isEmpty();
  }

  /** 이 조건이 묻는 것. 공구는 종류를 고른 뒤 그 종류의 길이를 묻는다. */
  List<ConditionField> fields(ConditionValues values) {
    return switch (kind) {
      case null -> List.of(input);
      case AEROSOL ->
          appliesTo(values)
              ? List.of(ConditionField.AEROSOL, input)
              : List.of(ConditionField.AEROSOL);
      case DRIVER, OTHER ->
          appliesTo(values)
              ? List.of(ConditionField.TOOL_TYPE, input)
              : List.of(ConditionField.TOOL_TYPE);
    };
  }

  /** {@link #fields} 가운데 아직 모르는 것. 스프레이인지는 몰라도 된다. */
  List<ConditionField> missingFields(ConditionValues values) {
    if (appliesTo(values)) {
      return value(values) == null ? List.of(input) : List.of();
    }
    boolean typeUnknown = kind != Kind.AEROSOL && (values == null || values.toolType() == null);
    return typeUnknown ? List.of(ConditionField.TOOL_TYPE) : List.of();
  }

  /** 합계에 더할 이 짐의 용량. 합치지 않는 조건이거나 용량을 모르면 null. */
  Long ownMl(ConditionValues values, int quantity) {
    return totalKey == null || !appliesTo(values) || values == null || values.containerMl() == null
        ? null
        : (long) values.containerMl() * quantity;
  }

  CarriageReason reason(CarriageReasonCode code) {
    return new CarriageReason(code, note, sourceUrl, effectiveDate, null, null);
  }

  CarriageReason totalExceeded(long totalMl) {
    return new CarriageReason(
        CarriageReasonCode.QUANTITY_EXCEEDED,
        note,
        sourceUrl,
        effectiveDate,
        null,
        null,
        totalMl,
        maxTotalMl);
  }

  private BigDecimal value(ConditionValues values) {
    if (values == null) {
      return null;
    }
    return switch (input) {
      case BATTERY_WH -> values.wattHours();
      case CONTAINER_ML ->
          values.containerMl() == null ? null : BigDecimal.valueOf(values.containerMl());
      case BLADE_LENGTH_CM -> values.bladeLengthCm();
      case TOOL_LENGTH_CM -> values.toolLengthCm();
      case AEROSOL, TOOL_TYPE -> throw new IllegalStateException("기준이 없는 입력: " + input);
    };
  }
}
