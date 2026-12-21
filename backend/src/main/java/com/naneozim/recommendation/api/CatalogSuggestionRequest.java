package com.naneozim.recommendation.api;

import jakarta.validation.constraints.NotNull;

/** openapi CatalogSuggestionRequest. 이름 길이는 앞뒤 공백을 지운 뒤 서비스가 본다. */
public record CatalogSuggestionRequest(@NotNull String name, @NotNull Boolean externalProcessing) {}
