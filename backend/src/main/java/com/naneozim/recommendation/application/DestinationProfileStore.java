package com.naneozim.recommendation.application;

import com.naneozim.recommendation.domain.DestinationProfile;
import com.naneozim.recommendation.domain.DestinationProfileRepository;
import com.naneozim.reference.domain.PackingTag;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 여행지 태그 캐시 저장. 모델 호출이 끝난 뒤 짧은 트랜잭션 하나로 저장만 한다(ai-packing.md 4장). */
@Component
class DestinationProfileStore {

  private final DestinationProfileRepository profiles;
  private final JdbcTemplate jdbc;

  DestinationProfileStore(DestinationProfileRepository profiles, JdbcTemplate jdbc) {
    this.profiles = profiles;
    this.jdbc = jdbc;
  }

  /**
   * 실시간으로 만든 태그를 GENERATED로 저장하고 저장된 행을 돌려준다. 같은 키를 다른 요청이 먼저 저장했으면 그 행을 그대로 쓴다. PostgreSQL은 제약 위반
   * 뒤 같은 트랜잭션에서 다시 읽을 수 없어 ON CONFLICT DO NOTHING으로 넣고 읽는다.
   */
  @Transactional
  public DestinationProfile saveGenerated(
      DestinationProfile.Key key, boolean known, List<PackingTag> tags) {
    // 엔티티 팩터리로 known=false·태그 규칙을 한 번 더 확인한다
    DestinationProfile generated =
        DestinationProfile.generated(
            key.destinationKey(), key.route(), key.startMonth(), key.tagVersion(), known, tags);
    String tagArray =
        generated.getTags().stream().map(Enum::name).collect(Collectors.joining(",", "{", "}"));
    jdbc.update(
        """
        INSERT INTO destination_profile
            (destination_key, route, start_month, tag_version, known, tags, source, created_at)
        VALUES (?, ?, ?, ?, ?, ?::varchar(20)[], 'GENERATED', now())
        ON CONFLICT ON CONSTRAINT destination_profile_pk DO NOTHING
        """,
        key.destinationKey(),
        key.route().name(),
        key.startMonth(),
        key.tagVersion(),
        known,
        tagArray);
    return profiles.findById(key).orElseThrow();
  }
}
