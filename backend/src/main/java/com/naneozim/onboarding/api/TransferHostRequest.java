package com.naneozim.onboarding.api;

import jakarta.validation.constraints.NotNull;

/** openapi TransferHostRequest. */
record TransferHostRequest(@NotNull Long memberId) {}
