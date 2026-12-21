package com.naneozim.recommendation.api;

import com.naneozim.item.domain.ItemCategory;
import com.naneozim.recommendation.application.SuggestedLine;

/** openapi SuggestedItem. 추천 이유는 넣지 않는다(log 12/21 처음 짐 고르기 API). */
public record SuggestedItem(
    long catalogItemId,
    String name,
    ItemCategory category,
    int quantity,
    boolean recommended,
    boolean carriageCaution) {

  public static SuggestedItem from(SuggestedLine line) {
    return new SuggestedItem(
        line.catalogItemId(),
        line.name(),
        line.category(),
        line.quantity(),
        line.recommended(),
        line.carriageCaution());
  }
}
