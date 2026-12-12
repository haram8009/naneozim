package com.naneozim.baggage.domain;

/**
 * 멤버의 수하물 허용량(GLOSSARY Baggage, data-model member_baggage). 항공편 없음이면 허용량은 null, 아니면 둘 다 있다. 가방 무게는
 * 위탁 가방 하나의 무게(g)다.
 */
public record BaggageValues(
    boolean noFlight, Integer cabinAllowanceG, Integer checkedAllowanceG, int bagWeightG) {

  public static BaggageValues noFlight(int bagWeightG) {
    return new BaggageValues(true, null, null, bagWeightG);
  }

  public static BaggageValues flight(int cabinAllowanceG, int checkedAllowanceG, int bagWeightG) {
    return new BaggageValues(false, cabinAllowanceG, checkedAllowanceG, bagWeightG);
  }
}
