package com.naneozim.onboarding.api;

import com.naneozim.onboarding.application.NewTrip;
import com.naneozim.trip.domain.Route;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

/** openapi CreateTripRequest. 길이와 날짜 규칙은 앞뒤 공백을 지운 뒤 서비스가 본다. */
public record CreateTripRequest(
    @NotNull String destination,
    @NotNull Route route,
    @NotNull LocalDate startDate,
    @NotNull LocalDate endDate,
    @NotNull String hostName) {

  NewTrip toNewTrip() {
    return new NewTrip(destination, route, startDate, endDate, hostName);
  }
}
