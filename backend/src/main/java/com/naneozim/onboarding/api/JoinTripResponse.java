package com.naneozim.onboarding.api;

import com.naneozim.trip.domain.BetaCohort;

/** tripId는 공개 ID(ADR 0009). betaCohort는 분류가 생기기 전에 만든 방이면 null(#707). */
public record JoinTripResponse(String tripId, long memberId, BetaCohort betaCohort) {}
