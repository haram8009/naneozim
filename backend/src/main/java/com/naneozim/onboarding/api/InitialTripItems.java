package com.naneozim.onboarding.api;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** openapi InitialTripItems. 같은 품목이 두 번 있는지와 제안에 있는지는 서비스가 본다. */
public record InitialTripItems(@NotNull @Size(max = 50) List<@NotNull Long> catalogItemIds) {}
