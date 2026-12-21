package com.naneozim.onboarding.api;

/** tripId는 공개 ID(ADR 0009). */
public record JoinTripResponse(String tripId, long memberId) {}
