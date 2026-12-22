package com.naneozim.onboarding.api;

import com.naneozim.trip.domain.Route;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

/** openapi UpdateTripRequest. 길이와 날짜 규칙은 서비스가 본다. */
record UpdateTripRequest(
    @NotNull String destination,
    @NotNull Route route,
    @NotNull LocalDate startDate,
    @NotNull LocalDate endDate) {}
