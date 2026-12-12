package com.naneozim.carriage.application;

import com.naneozim.baggage.application.BaggageService;
import com.naneozim.baggage.domain.BagRemaining;
import com.naneozim.baggage.domain.BaggageValues;
import com.naneozim.carriage.application.PackedWeights.BagTotals;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 멤버별 허용량과 가방 남은 정도(S18). 홈 `members[].bagRemainingPercent`와 다른 멤버의 짐 `baggage`의 재료다. 다른 멤버에게 그대로
 * 보여도 되는 값만 담는다. 가방 무게는 본인에게만 보이므로 넣지 않는다(api.md 보는 사람에 따라 빠지는 것, NT78).
 */
@Service
public class BagStatuses {

  private final BaggageService baggage;
  private final PackedWeights weights;

  BagStatuses(BaggageService baggage, PackedWeights weights) {
    this.baggage = baggage;
    this.weights = weights;
  }

  /** allowance는 허용량을 정하지 않았으면 null. remainingPercent는 막대를 그리지 않으면 null. */
  public record BagStatus(Allowance allowance, Integer remainingPercent) {}

  /** 다른 멤버에게 보이는 허용량(openapi MemberBaggage). 항공편 없음이면 둘 다 null. */
  public record Allowance(boolean noFlight, Integer cabinAllowanceG, Integer checkedAllowanceG) {}

  /** 여행방의 나가지 않은 멤버마다. */
  @Transactional(readOnly = true)
  public Map<Long, BagStatus> byMember(long tripId) {
    Map<Long, BaggageValues> allowances = baggage.findByTrip(tripId);
    return weights.byMember(tripId).entrySet().stream()
        .collect(
            Collectors.toUnmodifiableMap(
                Map.Entry::getKey, e -> status(allowances.get(e.getKey()), e.getValue())));
  }

  private static BagStatus status(BaggageValues values, BagTotals totals) {
    Allowance allowance =
        values == null
            ? null
            : new Allowance(
                values.noFlight(), values.cabinAllowanceG(), values.checkedAllowanceG());
    return new BagStatus(
        allowance, BagRemaining.percent(values, totals.cabinTotalG(), totals.checkedTotalG()));
  }
}
