package com.naneozim.item.application;

import com.naneozim.item.domain.ItemRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 여행방의 공용 짐 목록과 챙긴 수(api.md 담당·구매 '홈 (덧붙임)', S6, NT32). 공용 짐과 그 체크는 모든 멤버에게 공개이고, 구매 지출의 canDelete만
 * 보는 사람 기준이다(S21). 멤버 확인과 응답 조립(ItemResponse.of, Progress)은 부르는 쪽(홈 조립기)이 한다.
 */
@Service
public class SharedItems {

  private final ItemRepository items;
  private final PurchaseExpenses purchases;

  SharedItems(ItemRepository items, PurchaseExpenses purchases) {
    this.items = items;
    this.purchases = purchases;
  }

  /** 만든 순서. 구매 지출의 canDelete만 보는 사람에 따라 다르다(S21). */
  public record Summary(List<OwnItem> items, int checkedCount, int totalCount) {}

  @Transactional(readOnly = true)
  public Summary of(long tripId, long viewerMemberId) {
    var bought = purchases.inTrip(tripId, viewerMemberId);
    List<OwnItem> shared =
        items.findSharedByTripId(tripId).stream()
            .map(item -> new OwnItem(item, item.getValues()).withPurchase(bought))
            .toList();
    int checked = (int) shared.stream().filter(own -> own.values().checked()).count();
    return new Summary(shared, checked, shared.size());
  }
}
