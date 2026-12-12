package com.naneozim.baggage.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** openapi UpdateBaggageRequest. 항공편이 있을 때 허용량이 둘 다 있는지는 서비스가 본다. */
public record UpdateBaggageRequest(
    @NotNull Boolean noFlight,
    @Min(0) @Max(100_000) Integer cabinAllowanceG,
    @Min(0) @Max(100_000) Integer checkedAllowanceG,
    @Min(0) @Max(100_000) Integer bagWeightG) {}
