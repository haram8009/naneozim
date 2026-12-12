package com.naneozim.item.api;

import jakarta.validation.constraints.NotNull;

/** openapi AssignItemRequest. assigneeMemberId가 null이면 미정. */
public record AssignItemRequest(Long assigneeMemberId, @NotNull Long version) {}
