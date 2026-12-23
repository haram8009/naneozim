package com.naneozim.reference.application;

/** 사전 검색으로 찾은 품목. matchedAlias는 표준명보다 앞선 단계로 맞은 별칭이고 없으면 null. */
public record CatalogHit(
    long catalogItemId, String name, int defaultWeightG, String matchedAlias) {}
