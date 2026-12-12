package com.naneozim.view.api;

import com.naneozim.baggage.api.BaggageResponse;
import com.naneozim.carriage.api.CarriageByLocation;
import com.naneozim.item.api.ItemResponse;
import com.naneozim.view.application.MyItemsAssembler.MyItemsView;
import java.time.OffsetDateTime;
import java.util.List;

/** openapi MyItemsResponse. 무게 합계(bag)·확정은 #30 뒤 PR이 채운다. 그 전에는 0, null, 빈 목록이다. */
public record MyItemsResponse(
    List<MyItem> items,
    BaggageResponse baggage,
    BagSummary bag,
    OffsetDateTime confirmedAt,
    List<Object> confirmBlockers,
    List<Object> confirmWarnings) {

  /** openapi MyItem. carriage는 항공편 없음이면 null. */
  public record MyItem(ItemResponse item, CarriageByLocation carriage) {}

  /** openapi BagSummary. */
  public record BagSummary(int cabinTotalG, int checkedTotalG, int cabinOverG, int checkedOverG) {}

  static MyItemsResponse of(MyItemsView view) {
    return new MyItemsResponse(
        view.items().stream()
            .map(
                o ->
                    new MyItem(
                        ItemResponse.of(o),
                        view.carriage() == null
                            ? null
                            : CarriageByLocation.of(view.carriage().get(o.item().getId()))))
            .toList(),
        view.baggage() == null ? null : BaggageResponse.of(view.baggage()),
        new BagSummary(0, 0, 0, 0),
        null,
        List.of(),
        List.of());
  }
}
