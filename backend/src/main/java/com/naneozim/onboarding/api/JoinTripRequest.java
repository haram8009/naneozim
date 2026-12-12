package com.naneozim.onboarding.api;

import jakarta.validation.constraints.NotNull;

/** openapi JoinTripRequest. 길이는 앞뒤 공백을 지운 뒤 서비스가 본다. */
public record JoinTripRequest(@NotNull String name) {}
