package com.naneozim.recommendation.application;

import com.naneozim.recommendation.domain.DestinationProfileRepository;
import com.naneozim.recommendation.infra.ResponsesClient;
import tools.jackson.databind.json.JsonMapper;

/**
 * 미리 만들기가 실시간 추천과 같은 경로(DestinationTags → ModelCaller → ResponsesClient)로 태그를 찾게 한다. 같은 지시문·스키마·답
 * 처리를 쓰고, 서버 사용자 요청이 아니므로 계정당 분당 횟수 제한만 거치지 않는다. 사용자가 기다리지 않으니 다시 불러오기와 같은 8초를 기다린다.
 */
final class SeedTagSource {

  /** 횟수 제한을 거치지 않으니 계정 번호는 로그에도 남지 않는다. */
  private static final long SEED_USER = 0L;

  private SeedTagSource() {}

  static DestinationSeeder.TagSource of(
      DestinationProfileRepository profiles,
      DestinationProfileStore store,
      ResponsesClient client,
      JsonMapper json) {
    CallRateLimiter unlimited =
        new CallRateLimiter() {
          @Override
          boolean tryAcquire(long userId) {
            return true;
          }
        };
    DestinationTags tags =
        new DestinationTags(profiles, store, new ModelCaller(client, unlimited, json));
    return (name, route, month) -> tags.lookup(SEED_USER, name, route, month, Attempt.RETRY);
  }
}
