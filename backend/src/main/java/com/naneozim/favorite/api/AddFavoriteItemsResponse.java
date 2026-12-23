package com.naneozim.favorite.api;

import java.util.List;

/** openapi AddFavoriteItemsResponse. */
record AddFavoriteItemsResponse(List<Row> rows) {

  record Row(String clientRowId, Result result, FavoriteItemResponse item) {}

  enum Result {
    CREATED,
    ALREADY_SAVED
  }
}
