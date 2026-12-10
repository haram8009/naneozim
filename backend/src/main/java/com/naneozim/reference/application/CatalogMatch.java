package com.naneozim.reference.application;

/** 짐 이름과 맞는 품목과 그 예상 무게(1개당 g). */
public record CatalogMatch(long catalogItemId, int defaultWeightG) {}
