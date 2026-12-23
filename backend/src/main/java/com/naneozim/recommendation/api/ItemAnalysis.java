package com.naneozim.recommendation.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.naneozim.carriage.api.CarriageByLocation;
import com.naneozim.recommendation.application.AiUnavailableReason;
import com.naneozim.recommendation.application.ItemAnalyses;
import com.naneozim.recommendation.application.ItemAnalysisStatus;
import com.naneozim.recommendation.application.WeightSource;
import com.naneozim.reference.application.CatalogMatch;
import java.util.List;

/** openapi ItemAnalysis. */
record ItemAnalysis(
    String clientRowId,
    ItemAnalysisStatus status,
    CatalogCandidate catalogItem,
    @JsonInclude(JsonInclude.Include.NON_NULL) ItemAnalysisCandidate cautionItem,
    List<ItemAnalysisCandidate> candidates,
    Integer unitWeightG,
    WeightSource weightSource,
    boolean keepsDetail,
    CarriageByLocation availability,
    @JsonInclude(JsonInclude.Include.NON_NULL) AiUnavailableReason unavailableReason) {

  static ItemAnalysis from(ItemAnalyses.Result result) {
    CatalogMatch match = result.match();
    return new ItemAnalysis(
        result.clientRowId(),
        result.status(),
        match == null ? null : new CatalogCandidate(match.catalogItemId(), match.name()),
        result.cautionItem() == null ? null : ItemAnalysisCandidate.from(result.cautionItem()),
        result.candidates().stream().map(ItemAnalysisCandidate::from).toList(),
        result.unitWeightG(),
        result.weightSource(),
        result.keepsDetail(),
        CarriageByLocation.of(result.availability()),
        result.unavailableReason());
  }
}
