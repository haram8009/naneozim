package com.naneozim.item.api;

import jakarta.validation.constraints.NotNull;

/** openapi CheckItemRequest. version은 공용 짐에서만 쓴다. */
public record CheckItemRequest(@NotNull Boolean checked, Long version) {}
