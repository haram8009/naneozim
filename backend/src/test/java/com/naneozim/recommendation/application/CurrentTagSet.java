package com.naneozim.recommendation.application;

import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** 호환성 검사에서는 DB에 다음 버전 데이터가 함께 있다. 이 앱이 요청하는 버전을 기준으로 검사한다. */
public final class CurrentTagSet {
  public static final int VERSION = TagPrompt.TAG_VERSION;

  private static final Set<String> NAMES =
      Stream.concat(TagPrompt.DESTINATION_TAGS.stream(), TagPrompt.MONTH_TAGS.stream())
          .map(Enum::name)
          .collect(Collectors.toUnmodifiableSet());

  private CurrentTagSet() {}

  public static boolean includes(String name) {
    return NAMES.contains(name);
  }
}
