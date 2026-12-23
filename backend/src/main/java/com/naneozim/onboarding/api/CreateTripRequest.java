package com.naneozim.onboarding.api;

import com.naneozim.onboarding.application.NewTrip;
import com.naneozim.trip.domain.BetaCohort;
import com.naneozim.trip.domain.Route;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import tools.jackson.databind.annotation.JsonDeserialize;

/** openapi CreateTripRequest. 길이와 날짜 규칙은 앞뒤 공백을 지운 뒤 서비스가 본다. initialItems가 없으면 기본 목록 전부를 만든다. */
public record CreateTripRequest(
    @JsonDeserialize(using = TripNameDeserializer.class) String tripName,
    @NotNull String destination,
    @NotNull Route route,
    @NotNull LocalDate startDate,
    @NotNull LocalDate endDate,
    @NotNull String hostName,
    @Min(1) @Max(20) @Digits(integer = 2, fraction = 0) BigDecimal coverId,
    @Valid InitialTripItems initialItems,
    BetaCohort betaCohort) {

  NewTrip toNewTrip() {
    return new NewTrip(
        tripName,
        destination,
        route,
        startDate,
        endDate,
        hostName,
        coverId == null ? null : coverId.intValueExact(),
        initialItems == null ? null : initialItems.catalogItemIds(),
        betaCohort == null ? BetaCohort.REAL : betaCohort);
  }
}
