package com.naneozim.item.api;

import com.naneozim.item.application.ItemChange;
import com.naneozim.item.domain.ItemCategory;
import com.naneozim.item.domain.ItemLocation;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * openapi UpdateItemRequest. 보낸 필드만 바꾼다. 이름 길이는 앞뒤 공백을 지운 뒤 서비스가 본다. assigneeMemberId는 보내지 않으면
 * null이다 (AssigneeChange).
 */
public record UpdateItemRequest(
    @NotNull Long version,
    String name,
    @Min(1) Integer quantity,
    @Min(0) Integer weightG,
    ItemLocation location,
    Boolean visible,
    Boolean needsPurchase,
    ItemCategory category,
    AssigneeChange assigneeMemberId,
    Long catalogItemId) {

  ItemChange toChange() {
    return new ItemChange(
        version,
        name,
        quantity,
        weightG,
        location,
        visible,
        needsPurchase,
        category,
        assigneeMemberId != null,
        assigneeMemberId == null ? null : assigneeMemberId.memberId(),
        catalogItemId);
  }
}
