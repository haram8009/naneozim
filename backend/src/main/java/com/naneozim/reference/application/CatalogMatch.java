package com.naneozim.reference.application;

/** 짐 이름과 맞는 품목과 그 예상 무게(1개당 g). restricted는 반입 규칙이 있는 위험 품목인지(GLOSSARY 위험 품목). name은 표준명. */
public record CatalogMatch(
    long catalogItemId, int defaultWeightG, boolean restricted, String name) {}
