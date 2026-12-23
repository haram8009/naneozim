package com.naneozim.onboarding.api;

import com.naneozim.onboarding.application.InitialItemsChoice.Choices;
import com.naneozim.recommendation.api.SuggestedItem;
import java.util.List;

/** openapi InitialItemsResponse. */
public record InitialItemsResponse(
    boolean pending, List<SuggestedItem> items, List<InitialCandidate> candidates) {

  static InitialItemsResponse from(Choices choices) {
    return new InitialItemsResponse(
        choices.pending(),
        choices.items().stream().map(SuggestedItem::from).toList(),
        choices.candidates().stream().map(InitialCandidate::from).toList());
  }
}
