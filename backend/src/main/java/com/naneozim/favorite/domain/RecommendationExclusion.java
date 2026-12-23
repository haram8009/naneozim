package com.naneozim.favorite.domain;

/** 자동 추천에서 뺀 짐(GLOSSARY RecommendationExclusion). name은 뺄 때의 짐 이름이다. */
public record RecommendationExclusion(long id, String name) {}
