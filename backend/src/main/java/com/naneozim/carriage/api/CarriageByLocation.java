package com.naneozim.carriage.api;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.naneozim.carriage.application.CarriageResult;
import com.naneozim.carriage.application.Verdict;
import com.naneozim.item.domain.ItemLocation;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** openapi CarriageByLocation. 위치마다 판정. */
public record CarriageByLocation(
    @JsonProperty("CABIN") CarriageVerdict cabin,
    @JsonProperty("CHECKED") CarriageVerdict checked,
    @JsonProperty("ON_BODY") CarriageVerdict onBody) {

  /** openapi CarriageVerdict. */
  public record CarriageVerdict(
      CarriageResult result,
      String note,
      String sourceUrl,
      LocalDate effectiveDate,
      List<Verdict.CarriageReason> reasons) {

    static CarriageVerdict of(Verdict v) {
      return new CarriageVerdict(
          v.result(), v.note(), v.sourceUrl(), v.effectiveDate(), v.reasons());
    }
  }

  /** null이면(항공편 없음) null. */
  public static CarriageByLocation of(Map<ItemLocation, Verdict> byLocation) {
    if (byLocation == null) {
      return null;
    }
    return new CarriageByLocation(
        CarriageVerdict.of(byLocation.get(ItemLocation.CABIN)),
        CarriageVerdict.of(byLocation.get(ItemLocation.CHECKED)),
        CarriageVerdict.of(byLocation.get(ItemLocation.ON_BODY)));
  }
}
