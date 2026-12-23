package com.naneozim.item.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public record FavoriteReviewRequest(
    @NotNull Action action, @NotNull List<@Valid @NotNull Row> rows) {
  public enum Action {
    SAVE,
    SKIP,
    MANUAL
  }

  public record Row(@NotNull Long itemId, @NotNull Long version) {}
}
