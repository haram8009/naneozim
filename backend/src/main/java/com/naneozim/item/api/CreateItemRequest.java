package com.naneozim.item.api;

import com.naneozim.item.application.NewItem;
import com.naneozim.item.domain.ItemCategory;
import com.naneozim.item.domain.ItemLocation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** openapi CreateItemRequest. 이름 길이는 앞뒤 공백을 지운 뒤 서비스가 본다. */
public record CreateItemRequest(
    @NotNull ItemCategory category,
    @NotNull String name,
    @Min(1) Integer quantity,
    @Min(0) Integer weightG,
    Boolean weightEstimated,
    ItemLocation location,
    Boolean visible,
    Boolean needsPurchase,
    Long assigneeMemberId,
    Long catalogItemId,
    @Valid ItemConditions conditions) {

  NewItem toNewItem() {
    return new NewItem(
        category,
        name,
        quantity,
        weightG,
        Boolean.TRUE.equals(weightEstimated),
        location,
        visible,
        needsPurchase,
        assigneeMemberId,
        catalogItemId,
        ItemConditions.values(conditions));
  }
}
