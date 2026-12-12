package com.naneozim.baggage.api;

import com.naneozim.baggage.domain.BaggageValues;

/** openapi BaggageResponse. 본인에게만 주는 값이라 가방 무게를 담는다. */
public record BaggageResponse(
    boolean noFlight, Integer cabinAllowanceG, Integer checkedAllowanceG, int bagWeightG) {

  public static BaggageResponse of(BaggageValues values) {
    return new BaggageResponse(
        values.noFlight(),
        values.cabinAllowanceG(),
        values.checkedAllowanceG(),
        values.bagWeightG());
  }
}
