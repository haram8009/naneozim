package com.naneozim.view.api;

import com.naneozim.baggage.api.BaggageResponse;
import com.naneozim.carriage.api.CarriageByLocation;
import com.naneozim.carriage.api.ConfirmIssue;
import com.naneozim.carriage.application.MyBagCheck.Result;
import com.naneozim.item.api.ItemResponse;
import com.naneozim.trip.domain.BetaCohort;
import com.naneozim.view.application.MyItemsAssembler.MyItemsView;
import java.time.OffsetDateTime;
import java.util.List;

/** openapi MyItemsResponse. */
public record MyItemsResponse(
    List<MyItem> items,
    BaggageResponse baggage,
    BagSummary bag,
    OffsetDateTime confirmedAt,
    String warningVersion,
    List<ConfirmIssue> confirmBlockers,
    List<ConfirmIssue> confirmWarnings,
    BetaCohort betaCohort) {

  /** openapi MyItem. carriage는 항공편 없음이면 null. */
  public record MyItem(ItemResponse item, CarriageByLocation carriage) {}

  /** openapi BagSummary. */
  public record BagSummary(int cabinTotalG, int checkedTotalG, int cabinOverG, int checkedOverG) {}

  static MyItemsResponse of(MyItemsView mine) {
    Result view = mine.bag();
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
        new BagSummary(
            view.bag().cabinTotalG(),
            view.bag().checkedTotalG(),
            view.bag().cabinOverG(),
            view.bag().checkedOverG()),
        ConfirmIssue.time(view.confirmedAt()),
        view.warningVersion(),
        ConfirmIssue.of(view.blockers()),
        ConfirmIssue.of(view.warnings()),
        mine.betaCohort());
  }
}
