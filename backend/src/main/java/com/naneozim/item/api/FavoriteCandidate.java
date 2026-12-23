package com.naneozim.item.api;

public record FavoriteCandidate(
    long itemId,
    long version,
    String name,
    int quantity,
    Integer weightG,
    String location,
    int tripCount,
    boolean checked) {}
