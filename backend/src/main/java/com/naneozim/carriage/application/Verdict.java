package com.naneozim.carriage.application;

import java.time.LocalDate;

/** 한 위치의 판정과 그 근거(openapi CarriageVerdict). 규칙이 없으면 note·sourceUrl·effectiveDate는 null. */
public record Verdict(
    CarriageResult result, String note, String sourceUrl, LocalDate effectiveDate) {

  static Verdict bare(CarriageResult result) {
    return new Verdict(result, null, null, null);
  }
}
