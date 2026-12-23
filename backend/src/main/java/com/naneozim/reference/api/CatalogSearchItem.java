package com.naneozim.reference.api;

import com.naneozim.reference.application.CatalogHit;

/** openapi CatalogSearchItem. */
record CatalogSearchItem(long catalogItemId, String name, int unitWeightG, String matchedAlias) {

  static CatalogSearchItem from(CatalogHit hit) {
    return new CatalogSearchItem(
        hit.catalogItemId(), hit.name(), hit.defaultWeightG(), hit.matchedAlias());
  }
}
