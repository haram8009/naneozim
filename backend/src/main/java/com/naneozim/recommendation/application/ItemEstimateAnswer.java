package com.naneozim.recommendation.application;

import java.util.List;

/** 자동 분석 모델 답(ItemEstimatePrompt.schema). no는 보낸 이름의 번호다. */
record ItemEstimateAnswer(List<Row> rows) {

  record Row(Integer no, List<Long> ids, Integer unitWeightG, Long cautionItemId) {}
}
