package com.naneozim.recommendation.api;

import com.naneozim.recommendation.application.CatalogSuggestionStatus;
import com.naneozim.recommendation.application.CatalogSuggestions;
import java.util.List;

/** openapi CatalogSuggestionResponse. */
public record CatalogSuggestionResponse(
    CatalogSuggestionStatus status, List<CatalogCandidate> candidates, boolean keepsDetail) {

  static CatalogSuggestionResponse from(CatalogSuggestions.Result result) {
    return new CatalogSuggestionResponse(
        result.status(),
        result.candidates().stream()
            .map(entry -> new CatalogCandidate(entry.id(), entry.name()))
            .toList(),
        result.keepsDetail());
  }
}
