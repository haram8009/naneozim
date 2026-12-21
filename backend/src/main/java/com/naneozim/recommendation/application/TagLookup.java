package com.naneozim.recommendation.application;

import com.naneozim.recommendation.infra.ModelFailure;
import com.naneozim.reference.domain.PackingTag;
import java.util.List;

/**
 * 여행지 태그를 찾은 결과. 처음 짐 고르기 상태(api.md 처음 짐 고르기)와 같게 나눈다: 태그가 있으면 {@link Ready}, 모르는 곳이거나 태그가 0개면
 * {@link None}, 추천 기능이 꺼져 있으면 {@link Off}, 그 밖의 실패는 {@link Failed}.
 */
public sealed interface TagLookup {

  /** 쓸 수 있는 태그가 하나 이상인지. */
  default boolean hasTags() {
    return this instanceof Ready;
  }

  /** 캐시에 있거나 모델이 답한 태그. 하나 이상이다. */
  record Ready(List<PackingTag> tags) implements TagLookup {
    public Ready {
      tags = List.copyOf(tags);
      if (tags.isEmpty()) {
        throw new IllegalArgumentException("태그가 없으면 None이다");
      }
    }
  }

  /** 모델이 known=false로 답했거나 태그를 0개 골랐다. 실패가 아니라 저장해 두고 다시 불러오기도 없다. */
  record None() implements TagLookup {}

  /** 추천 기능이 꺼져 있어 모델을 부르지 않았다. */
  record Off() implements TagLookup {}

  /** 모델을 부르지 못했거나 쓸 답을 받지 못했다. 저장하지 않았으니 다시 불러오면 새로 부른다. 이유는 OFF가 아니다. */
  record Failed(ModelFailure reason) implements TagLookup {}
}
