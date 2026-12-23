package com.naneozim.recommendation.api;

import com.naneozim.recommendation.application.ItemAnalyses;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** openapi ItemAnalysisRow. 이름 길이와 줄 ID의 중복은 서비스가 본다. */
record ItemAnalysisRow(
    @NotNull @Size(min = 1, max = 40) String clientRowId,
    @NotNull String name,
    @NotNull @Min(1) Integer quantity,
    Long excludeItemId) {

  ItemAnalyses.Line toLine() {
    return new ItemAnalyses.Line(clientRowId, name, quantity, excludeItemId);
  }
}
