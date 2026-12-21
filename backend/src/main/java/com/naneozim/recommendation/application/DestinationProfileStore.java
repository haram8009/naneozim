package com.naneozim.recommendation.application;

import com.naneozim.recommendation.domain.DestinationProfile;
import com.naneozim.recommendation.domain.DestinationProfileRepository;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 여행지 태그 캐시 저장. 모델 호출이 끝난 뒤 짧은 트랜잭션 하나로 저장만 한다(ai-packing.md 4장). */
@Component
class DestinationProfileStore {

  private final DestinationProfileRepository profiles;

  DestinationProfileStore(DestinationProfileRepository profiles) {
    this.profiles = profiles;
  }

  /**
   * 실시간으로 만든 태그를 GENERATED로 저장하고 저장된 행을 돌려준다. 같은 여행지·노선·태그 버전을 잠근 뒤 다른 달 행을 찾아 늘 붙는 태그를 맞추므로, 다른 달이
   * 동시에 만들어져도 12개월이 같다. 같은 키를 다른 요청이 먼저 저장했으면 그 행을 그대로 쓴다. PostgreSQL은 제약 위반 뒤 같은 트랜잭션에서 다시 읽을 수 없어
   * ON CONFLICT DO NOTHING으로 넣고 읽는다.
   */
  @Transactional
  public DestinationProfile saveGenerated(DestinationProfile.Key key, TagAnswer answer) {
    profiles.lockDestination(
        key.destinationKey() + "|" + key.route().name() + "|" + key.tagVersion());
    Optional<DestinationProfile> sibling =
        profiles.findKnownSibling(
            key.destinationKey(), key.route().name(), key.tagVersion(), key.startMonth());
    DestinationTags.Merged merged = DestinationTags.merge(answer, sibling);
    // 엔티티 팩터리로 known=false·태그 규칙을 한 번 더 확인한다
    DestinationProfile generated =
        DestinationProfile.generated(
            key.destinationKey(),
            key.route(),
            key.startMonth(),
            key.tagVersion(),
            merged.known(),
            merged.tags());
    String tagArray =
        generated.getTags().stream().map(Enum::name).collect(Collectors.joining(",", "{", "}"));
    profiles.insertGeneratedIfAbsent(
        key.destinationKey(),
        key.route().name(),
        key.startMonth(),
        key.tagVersion(),
        merged.known(),
        tagArray);
    return profiles.findById(key).orElseThrow();
  }
}
