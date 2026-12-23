package com.naneozim.item.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public record ItemRecommendationRequest(@NotNull List<@Valid @NotNull Row> rows) {
  public record Row(@NotNull Long itemId, @NotNull Action action) {}

  public enum Action {
    SAVE,
    LATER,
    EXCLUDE,
    DISMISS
  }
}
