package com.naneozim.recommendation.application;

import com.naneozim.reference.domain.PackingTag;
import java.util.List;

/** 모델의 답. TagPrompt.SCHEMA와 같은 모양이다. */
record TagAnswer(Boolean known, List<PackingTag> destinationTags, List<PackingTag> monthTags) {

  /** strict 스키마라도 빠진 필드, null 태그, 다른 칸의 태그는 읽지 못한 것으로 본다. */
  boolean isComplete() {
    return known != null
        && destinationTags != null
        && monthTags != null
        && TagPrompt.DESTINATION_TAGS.containsAll(destinationTags)
        && TagPrompt.MONTH_TAGS.containsAll(monthTags);
  }
}
