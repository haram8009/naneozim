package com.naneozim.item.application;

import com.naneozim.item.domain.ConditionValues;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/** 저장할 때의 반입 검사(S25). item이 carriage를 모르도록 포트로 두고 carriage가 구현한다(ADR 0007). */
public interface SaveCarriage {

  /** 전면 금지인지를 정하는 값. 수량과 위치는 관계없다. catalogItemId는 품목과 맞지 않으면 null. */
  record Subject(Long catalogItemId, ConditionValues conditions) {}

  /**
   * after가 수량과 관계없이 어디에도 실을 수 없고 before는 그렇지 않았으면(새 짐이면 before가 null) 409 CARRIAGE_PROHIBITED를 던진다.
   * 챙길 사람이 없거나(미정, null), 허용량을 정하지 않았거나, 항공편 없음이면 막지 않는다(PRD 3-B).
   */
  void requireNotProhibited(long tripId, Long carrierMemberId, Subject before, Subject after);

  /** 저장이 끝난 짐의 최신 사유 코드(openapi SavedItemResponse.findings). 내가 챙기지 않거나 검사하지 않는 짐이면 null. */
  default List<String> findings(long tripId, long userId, long itemId) {
    return findings(tripId, userId, List.of(itemId)).get(itemId);
  }

  /** 여러 짐의 사유를 한 번에. 사유를 주지 않는 짐은 담지 않는다. */
  Map<Long, List<String>> findings(long tripId, long userId, Collection<Long> itemIds);
}
