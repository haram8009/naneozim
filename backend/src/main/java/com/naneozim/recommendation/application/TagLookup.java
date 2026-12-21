package com.naneozim.recommendation.application;

import com.naneozim.recommendation.infra.ModelFailure;
import com.naneozim.reference.domain.PackingTag;
import java.util.List;

/**
 * 여행지 태그를 찾은 결과(T06). 추천 API(T09)는 Found에 태그가 있으면 READY, 없으면 NONE, Failed는 이유가 OFF면 OFF, 나머지는
 * FAILED로 바꾼다(api.md 처음 짐 고르기).
 */
public sealed interface TagLookup {

  /** 쓸 수 있는 태그가 하나 이상인지. */
  default boolean hasTags() {
    return this instanceof Found found && !found.tags().isEmpty();
  }

  /** 캐시에 있거나 모델이 답했다. known=false면 태그가 없다. 태그 0개도 실패가 아니다. */
  record Found(boolean known, List<PackingTag> tags) implements TagLookup {
    public Found {
      tags = List.copyOf(tags);
    }
  }

  /** 모델을 부르지 못했거나 쓸 답을 받지 못했다. 저장하지 않았으니 다시 불러오면 새로 부른다. */
  record Failed(ModelFailure reason) implements TagLookup {}
}
