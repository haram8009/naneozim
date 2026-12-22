package com.naneozim.item.application;

import com.naneozim.item.domain.ItemCategory;
import com.naneozim.item.domain.ItemLocation;

/** 짐 추가 입력. category와 name 말고는 null이면 기본값이다(api.md 짐). catalogItemId는 이름 확인에서 고른 품목이다. */
public record NewItem(
    ItemCategory category,
    String name,
    Integer quantity,
    Integer weightG,
    ItemLocation location,
    Boolean visible,
    Boolean needsPurchase,
    Long assigneeMemberId,
    Long catalogItemId) {}
