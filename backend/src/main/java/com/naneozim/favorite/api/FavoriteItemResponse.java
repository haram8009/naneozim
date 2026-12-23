package com.naneozim.favorite.api;

import com.naneozim.favorite.domain.FavoriteItem;
import com.naneozim.item.api.ItemConditions;
import com.naneozim.item.api.ItemResponse.CatalogCandidate;
import com.naneozim.item.domain.ItemLocation;

/** openapi FavoriteItemResponse. */
record FavoriteItemResponse(
    long id,
    String name,
    int quantity,
    Integer weightG,
    boolean weightEstimated,
    ItemLocation location,
    CatalogCandidate catalogItem,
    ItemConditions conditions,
    long version) {

  static FavoriteItemResponse of(FavoriteItem item) {
    return new FavoriteItemResponse(
        item.id(),
        item.name(),
        item.quantity(),
        item.weightG(),
        item.weightEstimated(),
        item.location(),
        item.catalogItemId() == null
            ? null
            : new CatalogCandidate(item.catalogItemId(), item.catalogItemName()),
        ItemConditions.of(item.conditions()),
        item.version());
  }
}
