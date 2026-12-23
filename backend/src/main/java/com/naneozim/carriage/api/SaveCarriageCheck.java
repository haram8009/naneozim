package com.naneozim.carriage.api;

import com.naneozim.carriage.application.CarriageCheck;
import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.item.application.SaveCarriage;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** 짐 저장의 반입 검사 포트(S25). 오류의 latest를 응답 DTO로 만들어야 해서 api 계층에 둔다. */
@Component
class SaveCarriageCheck implements SaveCarriage {

  private final CarriageCheck check;

  SaveCarriageCheck(CarriageCheck check) {
    this.check = check;
  }

  @Override
  public void requireNotProhibited(
      long tripId, Long carrierMemberId, Subject before, Subject after) {
    check
        .newlyProhibited(tripId, carrierMemberId, before, after)
        .ifPresent(
            carriage -> {
              throw ApiException.conflict(
                  ErrorCode.CARRIAGE_PROHIBITED, CarriageByLocation.of(carriage));
            });
  }

  /** 짐은 이미 저장했으므로 그 사이 방을 나갔어도 오류로 바꾸지 않는다. */
  @Override
  public Map<Long, List<String>> findings(long tripId, long userId, Collection<Long> itemIds) {
    try {
      return check.findings(tripId, userId, itemIds);
    } catch (ApiException e) {
      return Map.of();
    }
  }
}
