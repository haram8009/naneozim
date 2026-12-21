package com.naneozim.recommendation.api;

import com.naneozim.trip.domain.Route;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

/** openapi PackingSuggestionRequest. 길이와 날짜 규칙은 앞뒤 공백을 지운 뒤 서비스가 본다(방 만들기와 같다). */
public record PackingSuggestionRequest(
    @NotNull String destination,
    @NotNull Route route,
    @NotNull LocalDate startDate,
    @NotNull LocalDate endDate,
    Boolean retry) {

  boolean isRetry() {
    return Boolean.TRUE.equals(retry);
  }
}
