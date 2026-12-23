package com.naneozim.recommendation.api;

import com.naneozim.reference.application.CatalogMatch;

/** openapi ItemAnalysisCandidate. */
record ItemAnalysisCandidate(long catalogItemId, String name, int unitWeightG) {

  static ItemAnalysisCandidate from(CatalogMatch item) {
    return new ItemAnalysisCandidate(item.catalogItemId(), item.name(), item.defaultWeightG());
  }
}
