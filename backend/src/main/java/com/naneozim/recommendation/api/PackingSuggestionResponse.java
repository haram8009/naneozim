package com.naneozim.recommendation.api;

import com.naneozim.recommendation.application.PackingSuggestions.Suggestion;
import com.naneozim.recommendation.application.SuggestionStatus;
import java.util.List;

/** openapi PackingSuggestionResponse. items는 공용·필수 짐을 분류별로 기본 짐, 추천 짐 순서로. */
public record PackingSuggestionResponse(SuggestionStatus status, List<SuggestedItem> items) {

  static PackingSuggestionResponse from(Suggestion suggestion) {
    return new PackingSuggestionResponse(
        suggestion.status(), suggestion.items().stream().map(SuggestedItem::from).toList());
  }
}
