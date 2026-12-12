package com.naneozim.item.application;

import com.naneozim.item.domain.ItemCategory;
import com.naneozim.item.domain.ItemLocation;

/**
 * 짐 수정 입력. version 말고는 null이면 바꾸지 않는다(openapi UpdateItemRequest). 담당자는 null이 미정이라 보냈는지를
 * changesAssignee로 따로 받는다.
 */
public record ItemChange(
    long version,
    String name,
    Integer quantity,
    Integer weightG,
    ItemLocation location,
    Boolean visible,
    Boolean needsPurchase,
    ItemCategory category,
    boolean changesAssignee,
    Long assigneeMemberId) {}
