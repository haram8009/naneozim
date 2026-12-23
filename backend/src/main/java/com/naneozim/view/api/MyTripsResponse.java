package com.naneozim.view.api;

import com.naneozim.view.api.TripHomeResponse.TripSummary;
import java.util.List;

/** openapi MyTripsResponse. 메뉴의 내 여행(#425). */
public record MyTripsResponse(List<MyTrip> trips) {

  public record MyTrip(TripSummary trip, int memberCount, boolean isHost) {}
}
