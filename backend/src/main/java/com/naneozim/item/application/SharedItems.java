package com.naneozim.item.application;

import com.naneozim.item.domain.ItemRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 여행방의 공용 짐 목록과 챙긴 수(api.md 담당·구매 '홈 (덧붙임)', S6, NT32). 공용 짐과 그 체크는 모든 멤버에게 공개라 보는 사람과 관계없이 같다. 멤버
 * 확인과 응답 조립(ItemResponse.of, Progress)은 부르는 쪽(홈 조립기)이 한다.
 */
@Service
public class SharedItems {

  private final ItemRepository items;

  SharedItems(ItemRepository items) {
    this.items = items;
  }

  /** 만든 순서. 구매 지출(purchaseExpense)은 #34 전까지 없다. */
  public record Summary(List<OwnItem> items, int checkedCount, int totalCount) {}

  @Transactional(readOnly = true)
  public Summary of(long tripId) {
    List<OwnItem> shared =
        items.findSharedByTripId(tripId).stream()
            .map(item -> new OwnItem(item, item.getValues()))
            .toList();
    int checked = (int) shared.stream().filter(own -> own.values().checked()).count();
    return new Summary(shared, checked, shared.size());
  }
}
