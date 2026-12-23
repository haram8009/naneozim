package com.naneozim.recommendation.application;

import java.util.List;

/** 사전에 없는 이름 하나를 AI로 분석한 결과. ids는 사전 안의 품목 번호 0~3개, unitWeightG는 모르면 null. */
record ItemEstimate(ItemAnalysisStatus status, List<Long> ids, Integer unitWeightG) {

  static ItemEstimate of(List<Long> ids, Integer unitWeightG) {
    boolean found = !ids.isEmpty() || unitWeightG != null;
    return new ItemEstimate(
        found ? ItemAnalysisStatus.READY : ItemAnalysisStatus.NONE, ids, unitWeightG);
  }

  static ItemEstimate empty(ItemAnalysisStatus status) {
    return new ItemEstimate(status, List.of(), null);
  }
}
