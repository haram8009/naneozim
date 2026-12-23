package com.naneozim.recommendation.application;

import com.naneozim.recommendation.infra.ModelFailure;
import java.util.List;

/**
 * 사전에 없는 이름 하나를 AI로 분석한 결과. ids는 사전 안의 품목 번호 0~3개, unitWeightG는 모르면 null. unavailableReason은 결과를 주지
 * 못했을 때만 있다.
 */
record ItemEstimate(
    ItemAnalysisStatus status,
    List<Long> ids,
    Integer unitWeightG,
    Long cautionItemId,
    AiUnavailableReason unavailableReason) {

  static ItemEstimate of(List<Long> ids, Integer unitWeightG) {
    return of(ids, unitWeightG, null);
  }

  static ItemEstimate of(List<Long> ids, Integer unitWeightG, Long cautionItemId) {
    boolean found = !ids.isEmpty() || unitWeightG != null;
    return new ItemEstimate(
        found ? ItemAnalysisStatus.READY : ItemAnalysisStatus.NONE,
        ids,
        unitWeightG,
        cautionItemId,
        null);
  }

  static ItemEstimate unavailable(ModelFailure failure) {
    ItemAnalysisStatus status =
        switch (failure) {
          case OFF, BUDGET -> ItemAnalysisStatus.OFF;
          case DECLINED -> ItemAnalysisStatus.CONSENT_REQUIRED;
          case DAILY_LIMIT -> ItemAnalysisStatus.LIMITED;
          default -> ItemAnalysisStatus.FAILED;
        };
    return new ItemEstimate(status, List.of(), null, null, AiUnavailableReason.of(failure));
  }
}
