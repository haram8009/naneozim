package com.naneozim.item.application;

import com.naneozim.item.domain.ConditionValues;
import com.naneozim.item.domain.ItemCategory;
import com.naneozim.item.domain.ItemLocation;

/**
 * 짐 수정 입력. version 말고는 null이면 바꾸지 않는다(openapi UpdateItemRequest). 담당자는 null이 미정이라 보냈는지를
 * changesAssignee로 따로 받는다. catalogItemId는 이름 확인에서 고른 품목이고, changesCatalogItem인데 null이면 고른 품목을 잊고
 * 이름으로 다시 찾는다. 보내지 않으면 이름이 바뀔 때만 이름으로 다시 찾는다. weightEstimated면 weightG가 직접 넣은 무게가 아니라 예상 무게다.
 * conditions는 보내면 통째로 바꾼다(S25).
 */
public record ItemChange(
    long version,
    String name,
    Integer quantity,
    Integer weightG,
    boolean weightEstimated,
    ItemLocation location,
    Boolean visible,
    Boolean needsPurchase,
    ItemCategory category,
    boolean changesAssignee,
    Long assigneeMemberId,
    boolean changesCatalogItem,
    Long catalogItemId,
    ConditionValues conditions) {}
