package com.naneozim.onboarding.api;

import com.naneozim.favorite.api.FavoriteCopyRow;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** openapi ChooseInitialItemsRequest. 같은 품목이 두 번 있는지와 고를 짐에 있는지는 서비스가 본다. */
public record ChooseInitialItemsRequest(
    @NotNull @Size(max = 50) List<@NotNull Long> catalogItemIds,
    @Size(max = 50) List<@NotNull Long> manuallySelectedCatalogItemIds,
    @Size(max = 50) List<@NotNull @Valid FavoriteCopyRow> favorites) {}
