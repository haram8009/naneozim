package com.naneozim.carriage.application;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDate;
import java.util.List;

/** 한 위치의 판정과 그 근거(openapi CarriageVerdict). 규칙이 없으면 note·sourceUrl·effectiveDate는 null. */
public record Verdict(
    CarriageResult result,
    String note,
    String sourceUrl,
    LocalDate effectiveDate,
    List<CarriageReason> reasons) {

  public enum CarriageReasonCode {
    PROHIBITED,
    INVALID_LOCATION,
    CONDITION_NOT_MET,
    QUANTITY_EXCEEDED,
    CONDITION_REQUIRED,
    UNMATCHED,
    UNREVIEWED,
    OUT_OF_SCOPE,
    REVIEW_OVERDUE
  }

  public record CarriageReason(
      CarriageReasonCode code,
      String note,
      String sourceUrl,
      LocalDate effectiveDate,
      Long totalQuantity,
      Integer maxQuantity,
      @JsonInclude(JsonInclude.Include.NON_NULL) Long totalMl,
      @JsonInclude(JsonInclude.Include.NON_NULL) Integer maxMl) {

    CarriageReason(
        CarriageReasonCode code,
        String note,
        String sourceUrl,
        LocalDate effectiveDate,
        Long totalQuantity,
        Integer maxQuantity) {
      this(code, note, sourceUrl, effectiveDate, totalQuantity, maxQuantity, null, null);
    }
  }

  static Verdict review(CarriageReasonCode code) {
    return new Verdict(
        CarriageResult.NEEDS_REVIEW,
        null,
        null,
        null,
        List.of(new CarriageReason(code, null, null, null, null, null)));
  }
}
