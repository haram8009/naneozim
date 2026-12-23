package com.naneozim.recommendation.api;

import com.naneozim.common.security.LoginUser;
import com.naneozim.recommendation.application.ItemAnalyses;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ItemAnalysisController {

  private final ItemAnalyses analyses;

  ItemAnalysisController(ItemAnalyses analyses) {
    this.analyses = analyses;
  }

  /** 짐 자동 분석(S24). AI를 쓰지 못해도 200과 줄마다 상태를 준다. */
  @PostMapping("/trips/{tripId}/item-analyses")
  ItemAnalysesResponse analyze(
      @AuthenticationPrincipal LoginUser user,
      @PathVariable long tripId,
      @Valid @RequestBody ItemAnalysesRequest body) {
    return new ItemAnalysesResponse(
        analyses
            .analyze(
                tripId, user.userId(), body.rows().stream().map(ItemAnalysisRow::toLine).toList())
            .stream()
            .map(ItemAnalysis::from)
            .toList());
  }
}
