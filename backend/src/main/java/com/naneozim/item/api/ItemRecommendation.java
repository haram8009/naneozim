package com.naneozim.item.api;

public record ItemRecommendation(
    long itemId, String name, int quantity, Integer weightG, String location, int tripCount) {}
