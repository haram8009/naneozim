package com.naneozim.recommendation.application;

import com.naneozim.trip.domain.Route;
import java.util.List;

/**
 * 미리 만들 여행지 하나(docs/plan/ai-destinations.md 한 줄). 모델에는 대표 이름만 보내고, 결과는 별칭 키마다 한 행으로 넣는다(V10
 * destination_profile).
 *
 * @param keys 정규화한 목적지 키. 첫 번째가 대표 이름이다
 */
record SeedDestination(String name, Route route, List<String> keys) {
  SeedDestination {
    keys = List.copyOf(keys);
  }
}
