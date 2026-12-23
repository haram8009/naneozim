package com.naneozim.recommendation.api;

import java.util.List;

public record ScanConfirmResponse(List<Row> rows, boolean confirmationCleared, boolean confirmed) {
  public enum Result {
    CHECKED,
    ALREADY_CHECKED,
    CREATED,
    HELD,
    REJECTED,
    FAILED
  }

  public record Row(String clientRowId, Result result, Long itemId, List<String> findings) {}
}
