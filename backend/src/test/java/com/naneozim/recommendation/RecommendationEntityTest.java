package com.naneozim.recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.member.domain.Member;
import com.naneozim.member.domain.MemberRepository;
import com.naneozim.recommendation.domain.DestinationProfile;
import com.naneozim.recommendation.domain.DestinationProfileRepository;
import com.naneozim.recommendation.domain.RecommendationStatus;
import com.naneozim.recommendation.domain.TripRecommendation;
import com.naneozim.recommendation.domain.TripRecommendationRepository;
import com.naneozim.reference.domain.PackingTag;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.TripFixtures;
import com.naneozim.trip.domain.Route;
import jakarta.persistence.EntityManager;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

// 엔티티가 V10 표와 맞는지(태그 배열 포함) 저장했다 다시 읽어 본다
@IntegrationTest
@Transactional
class RecommendationEntityTest {

  @Autowired DestinationProfileRepository profiles;
  @Autowired TripRecommendationRepository recommendations;
  @Autowired MemberRepository members;
  @Autowired EntityManager em;
  @Autowired JdbcTemplate jdbc;

  @Test
  void 여행지_태그를_저장하고_다시_읽는다() {
    profiles.save(
        DestinationProfile.generated(
            "okinawa", Route.INTERNATIONAL, 6, 1, true, List.of(PackingTag.HOT, PackingTag.WATER)));
    em.flush();
    em.clear();

    DestinationProfile found =
        profiles
            .findById(new DestinationProfile.Key("okinawa", Route.INTERNATIONAL, 6, 1))
            .orElseThrow();
    assertThat(found.isKnown()).isTrue();
    assertThat(found.getTags()).containsExactly(PackingTag.HOT, PackingTag.WATER);
    assertThat(found.getSource()).isEqualTo(DestinationProfile.Source.GENERATED);
    assertThat(found.getReviewedAt()).isNull();
  }

  @Test
  void 모르는_여행지는_태그_없이_저장한다() {
    profiles.save(DestinationProfile.generated("qwer", Route.DOMESTIC, 1, 1, false, List.of()));
    em.flush();
    em.clear();

    DestinationProfile found =
        profiles.findById(new DestinationProfile.Key("qwer", Route.DOMESTIC, 1, 1)).orElseThrow();
    assertThat(found.isKnown()).isFalse();
    assertThat(found.getTags()).isEmpty();
  }

  @Test
  void 방의_추천_상태와_태그를_저장하고_다시_읽는다() {
    long trip = new TripFixtures(jdbc).trip();
    recommendations.save(TripRecommendation.ready(trip, List.of(PackingTag.COLD, PackingTag.DRY)));
    em.flush();
    em.clear();

    TripRecommendation found = recommendations.findById(trip).orElseThrow();
    assertThat(found.getStatus()).isEqualTo(RecommendationStatus.READY);
    assertThat(found.getTags()).containsExactly(PackingTag.COLD, PackingTag.DRY);
  }

  @Test
  void 추천을_못_한_방은_태그가_비어_있다() {
    long trip = new TripFixtures(jdbc).trip();
    recommendations.save(TripRecommendation.without(trip, RecommendationStatus.SKIPPED));
    em.flush();
    em.clear();

    TripRecommendation found = recommendations.findById(trip).orElseThrow();
    assertThat(found.getStatus()).isEqualTo(RecommendationStatus.SKIPPED);
    assertThat(found.getTags()).isEmpty();
  }

  @Test
  // 처음 짐 고르기(T11) 전까지 참여는 개인 짐을 바로 만든다. 그 사이 참여한 멤버가 T11 뒤 다시 고르면 개인 짐이 두 벌 생기므로
  // 참여 시각에 고른 것으로 둔다(api.md 기존 데이터)
  void 처음_짐_고르기_전에는_참여한_멤버가_참여_시각에_짐을_고른_것으로_둔다() {
    long trip = new TripFixtures(jdbc).trip();
    long user = new TripFixtures(jdbc).user(8811);
    Member member = members.save(new Member(trip, user, "하람"));
    em.flush();
    em.clear();

    assertThat(members.findById(member.getId()).orElseThrow().hasChosenInitialItems()).isTrue();
  }
}
