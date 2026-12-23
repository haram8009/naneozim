package com.naneozim.favorite.api;

import com.naneozim.favorite.application.FavoriteChange;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** openapi UpdateFavoriteItemRequest. 보낸 필드만 바꾼다. */
record UpdateFavoriteItemRequest(
    @NotNull Long version,
    String name,
    @Min(1) Integer quantity,
    @Min(0) Integer weightG,
    LocationChange location,
    Long catalogItemId) {

  FavoriteChange toChange() {
    return new FavoriteChange(
        version,
        name,
        quantity,
        weightG,
        location != null,
        location == null ? null : location.location(),
        catalogItemId);
  }
}
