package com.naneozim.favorite.api;

import com.naneozim.favorite.application.NewFavorite;
import com.naneozim.item.api.ItemConditions;
import com.naneozim.item.domain.ItemLocation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** openapi AddFavoriteItemsRequest. 이름 길이는 앞뒤 공백을 지운 뒤 서비스가 본다. */
record AddFavoriteItemsRequest(
    @NotNull @Size(min = 1, max = 50) List<@NotNull @Valid NewFavoriteItem> rows) {

  /** openapi NewFavoriteItem. */
  record NewFavoriteItem(
      @NotNull @Size(min = 1, max = 40) String clientRowId,
      @NotNull String name,
      @Min(1) Integer quantity,
      @Min(0) Integer weightG,
      ItemLocation location,
      Long catalogItemId,
      @Valid ItemConditions conditions) {

    NewFavorite toNewFavorite() {
      return new NewFavorite(
          name, quantity, weightG, location, catalogItemId, ItemConditions.values(conditions));
    }
  }
}
