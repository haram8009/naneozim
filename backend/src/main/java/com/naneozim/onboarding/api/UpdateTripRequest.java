package com.naneozim.onboarding.api;

import com.naneozim.trip.domain.Route;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import java.time.LocalDate;
import tools.jackson.databind.annotation.JsonDeserialize;

/** openapi UpdateTripRequest. 길이와 날짜 규칙은 서비스가 본다. */
record UpdateTripRequest(
    @JsonDeserialize(using = TripNameDeserializer.class) String tripName,
    String destination,
    Route route,
    LocalDate startDate,
    LocalDate endDate,
    @Valid CoverChange coverId) {
  @AssertTrue
  public boolean isCompleteOrCoverOnly() {
    if (destination == null && route == null && startDate == null && endDate == null) {
      return tripName == null && coverId != null;
    }
    return destination != null && route != null && startDate != null && endDate != null;
  }
}
