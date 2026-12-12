package com.naneozim.view.api;

import com.naneozim.item.api.ItemResponse;
import com.naneozim.view.application.MemberItems;
import java.util.List;

/** openapi MemberItemsResponse. 다른 멤버에게 보이는 것만 담는다(ADR 0004). baggage는 허용량을 정하지 않았으면 null. */
public record MemberItemsResponse(
    List<ItemResponse> sharedItems,
    List<VisibleItem> visibleItems,
    int privateWeightG,
    List<String> uncheckedRequiredItemNames,
    Progress progress,
    boolean confirmed,
    MemberBaggage baggage) {

  /** openapi VisibleItem. 체크 여부는 담지 않는다. */
  public record VisibleItem(String name, int quantity, Integer weightG) {}

  /** openapi Progress. */
  public record Progress(int checkedCount, int totalCount) {}

  /** openapi MemberBaggage. 가방 무게는 없다. */
  public record MemberBaggage(
      boolean noFlight, Integer cabinAllowanceG, Integer checkedAllowanceG) {}

  static MemberItemsResponse of(MemberItems m) {
    return new MemberItemsResponse(
        m.sharedItems().stream().map(ItemResponse::of).toList(),
        m.visibleItems().stream()
            .map(v -> new VisibleItem(v.name(), v.quantity(), v.weightG()))
            .toList(),
        m.privateWeightG(),
        m.uncheckedRequiredItemNames(),
        new Progress(m.checkedCount(), m.totalCount()),
        m.confirmed(),
        m.allowance() == null
            ? null
            : new MemberBaggage(
                m.allowance().noFlight(),
                m.allowance().cabinAllowanceG(),
                m.allowance().checkedAllowanceG()));
  }
}
