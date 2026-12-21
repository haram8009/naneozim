package com.naneozim.recommendation.application;

import com.naneozim.item.domain.ItemCategory;

/**
 * 처음 짐 고르기의 한 줄(api.md 처음 짐 고르기 SuggestedItem).
 *
 * @param quantity 기본 + 박당 × 박 수. 1 이상이다
 * @param recommended true면 여행지 추천, false면 기본 짐
 * @param carriageCaution 반입 규칙이 있는 품목
 */
public record SuggestedLine(
    long catalogItemId,
    String name,
    ItemCategory category,
    int quantity,
    boolean recommended,
    boolean carriageCaution) {}
