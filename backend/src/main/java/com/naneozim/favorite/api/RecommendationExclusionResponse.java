package com.naneozim.favorite.api;

import com.naneozim.favorite.domain.RecommendationExclusion;

/** openapi RecommendationExclusionResponse. */
record RecommendationExclusionResponse(long id, String name) {

  static RecommendationExclusionResponse of(RecommendationExclusion exclusion) {
    return new RecommendationExclusionResponse(exclusion.id(), exclusion.name());
  }
}
