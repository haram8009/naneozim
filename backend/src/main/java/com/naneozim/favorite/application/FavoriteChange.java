package com.naneozim.favorite.application;

import com.naneozim.item.domain.ConditionValues;
import com.naneozim.item.domain.ItemLocation;

/**
 * 수정 입력. version 말고는 null이면 바꾸지 않는다. 위치는 null이 '정하지 않음'이라 보냈는지를 changesLocation으로 따로 받는다.
 * conditions는 보내면 통째로 바꾸고, 아는 값이 하나도 없으면 비운다.
 */
public record FavoriteChange(
    long version,
    String name,
    Integer quantity,
    Integer weightG,
    boolean changesLocation,
    ItemLocation location,
    Long catalogItemId,
    ConditionValues conditions) {}
