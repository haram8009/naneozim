package com.naneozim.recommendation.api;

import com.naneozim.item.domain.ItemLocation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;

public record ScanConfirmRequest(
    @NotNull UUID requestId,
    @NotNull UUID analysisId,
    @NotEmpty @Size(max = 100) List<@NotNull @Valid Row> rows) {
  public enum Action {
    CHECK,
    CREATE
  }

  public record Row(
      @NotBlank @Size(max = 64) String clientRowId,
      @NotNull Action action,
      Long itemId,
      Long version,
      String name,
      Integer quantity,
      ItemLocation location,
      Boolean allowDuplicate) {}
}
