package com.naneozim.view.api;

import com.naneozim.item.api.ItemResponse;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * openapi MyItemsResponse. 허용량(baggage)은 #28, 반입 판정(carriage)·무게 합계(bag)·확정은 #30이 채운다. 그 전에는 null,
 * 0, 빈 목록이다.
 */
public record MyItemsResponse(
    List<MyItem> items,
    Object baggage,
    BagSummary bag,
    OffsetDateTime confirmedAt,
    List<Object> confirmBlockers,
    List<Object> confirmWarnings) {

  /** openapi MyItem. carriage는 #30 전까지 null. */
  public record MyItem(ItemResponse item, Object carriage) {}

  /** openapi BagSummary. #30 전까지 모두 0. */
  public record BagSummary(int cabinTotalG, int checkedTotalG, int cabinOverG, int checkedOverG) {}

  static MyItemsResponse of(List<ItemResponse> items) {
    return new MyItemsResponse(
        items.stream().map(i -> new MyItem(i, null)).toList(),
        null,
        new BagSummary(0, 0, 0, 0),
        null,
        List.of(),
        List.of());
  }
}
