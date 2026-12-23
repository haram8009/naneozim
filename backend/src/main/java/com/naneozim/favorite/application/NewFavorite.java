package com.naneozim.favorite.application;

import com.naneozim.item.domain.ConditionValues;
import com.naneozim.item.domain.ItemLocation;

/** 저장할 짐. name 말고는 null이면 기본값이다. catalogItemId는 고른 품목이고, 없으면 이름으로 찾는다. */
public record NewFavorite(
    String name,
    Integer quantity,
    Integer weightG,
    ItemLocation location,
    Long catalogItemId,
    ConditionValues conditions) {}
