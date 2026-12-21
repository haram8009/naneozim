package com.naneozim.recommendation.application;

import com.naneozim.reference.domain.PackingTag;
import java.util.List;

/** 모델의 답. TagPrompt.SCHEMA와 같은 모양이다. */
record TagAnswer(Boolean known, List<PackingTag> tags) {

  /** strict 스키마라도 빠진 필드나 null 태그는 읽지 못한 것으로 본다. */
  boolean isComplete() {
    return known != null && tags != null && !tags.contains(null);
  }
}
