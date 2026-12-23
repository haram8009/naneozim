package com.naneozim.onboarding.api;

import com.naneozim.item.domain.ItemLocation;
import com.naneozim.onboarding.application.InitialItemsChoice.Candidate;
import com.naneozim.onboarding.application.InitialItemsChoice.Source;

/** openapi InitialCandidate. */
public record InitialCandidate(
    Source source,
    Long favoriteId,
    Long catalogItemId,
    String name,
    int quantity,
    ItemLocation location,
    boolean carriageCaution,
    boolean alreadyAdded,
    boolean selected) {

  static InitialCandidate from(Candidate c) {
    return new InitialCandidate(
        c.source(),
        c.favoriteId(),
        c.catalogItemId(),
        c.name(),
        c.quantity(),
        c.location(),
        c.carriageCaution(),
        c.alreadyAdded(),
        c.source() != Source.SUGGESTED && !c.alreadyAdded());
  }
}
