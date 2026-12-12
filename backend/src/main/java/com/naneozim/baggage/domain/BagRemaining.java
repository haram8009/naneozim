package com.naneozim.baggage.domain;

/**
 * 가방이 남은 정도(S18). 위탁 기준 (허용량 − 가방 무게 − 위탁 짐 합계) ÷ 허용량, 소수점은 버리고 넘으면 0이다. 위탁이 0이면 기내 기준이고 가방 무게는 기내에
 * 더한다(api.md 수하물 계산). 항공편 없음, 허용량 없음, 둘 다 0이면 null(막대 없음).
 */
public final class BagRemaining {

  private BagRemaining() {}

  /**
   * @param cabinTotalG 기내 짐 합계(가방 무게 제외)
   * @param checkedTotalG 위탁 짐 합계(가방 무게 제외). 가방 무게를 더할 때는 long으로 세어 넘치지 않는다
   */
  public static Integer percent(BaggageValues baggage, int cabinTotalG, int checkedTotalG) {
    if (baggage == null || baggage.noFlight()) {
      return null;
    }
    int checked = baggage.checkedAllowanceG();
    if (checked > 0) {
      return percent(checked, (long) baggage.bagWeightG() + checkedTotalG);
    }
    int cabin = baggage.cabinAllowanceG();
    if (cabin > 0) {
      return percent(cabin, (long) baggage.bagWeightG() + cabinTotalG);
    }
    return null;
  }

  private static int percent(long allowanceG, long usedG) {
    long left = allowanceG - usedG;
    return left <= 0 ? 0 : (int) (left * 100 / allowanceG);
  }
}
