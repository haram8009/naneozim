package com.naneozim.favorite.domain;

import com.naneozim.item.domain.ItemLocation;

/** 자주 챙기는 짐(GLOSSARY FavoriteItem). 여행에 넣을 때 복사할 기본값이라 체크와 판정은 없다. location이 null이면 정하지 않은 것이다. */
public record FavoriteItem(
    long id,
    String name,
    Long catalogItemId,
    String catalogItemName,
    int quantity,
    Integer weightG,
    boolean weightEstimated,
    ItemLocation location,
    long version) {}
