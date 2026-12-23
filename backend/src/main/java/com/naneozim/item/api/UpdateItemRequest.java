package com.naneozim.item.api;

import com.naneozim.item.application.ItemChange;
import com.naneozim.item.domain.ItemCategory;
import com.naneozim.item.domain.ItemLocation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * openapi UpdateItemRequest. 보낸 필드만 바꾼다. 이름 길이는 앞뒤 공백을 지운 뒤 서비스가 본다. assigneeMemberId와
 * catalogItemId는 보내지 않으면 null이다 (AssigneeChange, CatalogItemChange).
 */
public record UpdateItemRequest(
    @NotNull Long version,
    String name,
    @Min(1) Integer quantity,
    @Min(0) Integer weightG,
    Boolean weightEstimated,
    ItemLocation location,
    Boolean visible,
    Boolean needsPurchase,
    @JsonDeserialize(using = CategoryDeserializer.class) ItemCategory category,
    AssigneeChange assigneeMemberId,
    CatalogItemChange catalogItemId,
    @Valid ItemConditions conditions) {

  ItemChange toChange() {
    return new ItemChange(
        version,
        name,
        quantity,
        weightG,
        Boolean.TRUE.equals(weightEstimated),
        location,
        visible,
        needsPurchase,
        category,
        assigneeMemberId != null,
        assigneeMemberId == null ? null : assigneeMemberId.memberId(),
        catalogItemId != null,
        catalogItemId == null ? null : catalogItemId.catalogItemId(),
        ItemConditions.values(conditions));
  }

  /** PATCH의 category는 생략할 수 있지만 명시적인 null은 허용하지 않는다. */
  static class CategoryDeserializer extends ValueDeserializer<ItemCategory> {
    @Override
    public ItemCategory deserialize(JsonParser p, DeserializationContext ctxt) {
      return ctxt.readValue(p, ItemCategory.class);
    }

    @Override
    public ItemCategory getNullValue(DeserializationContext ctxt) {
      return ctxt.reportInputMismatch(ItemCategory.class, "category must not be null");
    }

    @Override
    public Object getAbsentValue(DeserializationContext ctxt) {
      return null;
    }
  }
}
