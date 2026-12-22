package com.naneozim.recommendation.application;

import com.naneozim.recommendation.application.ModelResult.Failure;
import com.naneozim.recommendation.application.ModelResult.Success;
import com.naneozim.recommendation.application.TagLookup.Failed;
import com.naneozim.recommendation.application.TagLookup.None;
import com.naneozim.recommendation.application.TagLookup.Off;
import com.naneozim.recommendation.application.TagLookup.Origin;
import com.naneozim.recommendation.application.TagLookup.Ready;
import com.naneozim.recommendation.domain.DestinationProfile;
import com.naneozim.recommendation.domain.DestinationProfileRepository;
import com.naneozim.recommendation.infra.ModelFailure;
import com.naneozim.recommendation.infra.ResponsesRequest;
import com.naneozim.reference.domain.CatalogNames;
import com.naneozim.reference.domain.PackingTag;
import com.naneozim.trip.domain.Route;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * 여행지 태그 추출과 캐시(T06, ai-packing.md 7장). 목적지 키·노선·출발 월·태그 버전으로 캐시를 먼저 보고, 있으면(SEEDED 포함) 모델을 부르지
 * 않는다. 없으면 트랜잭션 밖에서 모델을 한 번 부르고 답을 GENERATED로 저장한다. 같은 여행지의 다른 달 행이 있으면 늘 붙는 태그는 그 행 것을 써서 12개월을 같게
 * 맞춘다. 실패는 저장하지 않는다.
 */
@Service
public class DestinationTags {

  /** destination_profile.destination_key VARCHAR(20). 방 만들기 목적지도 20자까지다. */
  static final int MAX_KEY_LENGTH = 20;

  private final DestinationProfileRepository profiles;
  private final DestinationProfileStore store;
  private final ModelCaller modelCaller;

  DestinationTags(
      DestinationProfileRepository profiles,
      DestinationProfileStore store,
      ModelCaller modelCaller) {
    this.profiles = profiles;
    this.store = store;
    this.modelCaller = modelCaller;
  }

  /** 목적지 키: NFC, 공백 제거, 영문 소문자(V10 destination_profile). */
  static String key(String destination) {
    return CatalogNames.normalize(destination);
  }

  /**
   * 트랜잭션 밖에서 부른다. 목적지는 앞뒤 공백을 지우면 비어 있지 않아야 한다(방 만들기 입력 검사 뒤).
   *
   * @param userId 계정당 호출 횟수를 셀 사용자
   */
  public TagLookup lookup(
      long userId, String destination, Route route, int startMonth, Attempt attempt) {
    Optional<TagLookup> stored = stored(destination, route, startMonth);
    if (stored.isPresent()) {
      return stored.get();
    }
    String trimmed = destination.strip();
    DestinationProfile.Key key =
        new DestinationProfile.Key(key(trimmed), route, startMonth, TagPrompt.TAG_VERSION);
    ResponsesRequest request =
        new ResponsesRequest(
            TagPrompt.INSTRUCTIONS,
            TagPrompt.input(trimmed, route, startMonth),
            TagPrompt.SCHEMA_NAME,
            TagPrompt.SCHEMA,
            TagPrompt.MAX_OUTPUT_TOKENS);
    ModelResult<TagAnswer> result = modelCaller.call(userId, request, TagAnswer.class, attempt);
    return switch (result) {
      case Failure<TagAnswer> failure ->
          failure.reason() == ModelFailure.OFF ? new Off() : new Failed(failure.reason());
      case Success<TagAnswer> success ->
          success.value().isComplete()
              ? found(store.saveGenerated(key, success.value()), Origin.GENERATED)
              : new Failed(ModelFailure.PARSE_ERROR);
    };
  }

  /**
   * 저장된 결과만 본다. 모델을 부르지 않아 트랜잭션 안에서 불러도 된다. {@link #lookup}이 모델 없이 정할 수 있는 결과(캐시, 키가 너무 긴 목적지의
   * None)를 주고, 그 밖에는 빈 값이다.
   */
  public Optional<TagLookup> stored(String destination, Route route, int startMonth) {
    String key = key(destination.strip());
    if (key.isEmpty()) {
      throw new IllegalArgumentException("목적지가 비어 있다");
    }
    if (key.length() > MAX_KEY_LENGTH) {
      // 20자 입력이 소문자로 바꾸며 길어진 경우뿐이다('İ' 등). 여행지 이름으로 보기 어려워 모르는 곳으로 둔다
      return Optional.of(new None());
    }
    return profiles
        .findById(new DestinationProfile.Key(key, route, startMonth, TagPrompt.TAG_VERSION))
        .map(profile -> found(profile, storedOrigin(profile)));
  }

  /** 모델 답과 같은 여행지의 다른 달 행을 합친 저장할 값. */
  record Merged(boolean known, List<PackingTag> tags) {}

  /**
   * 늘 붙는 태그는 같은 여행지의 다른 달 행이 있으면 그 행 것을, 없으면 이번 답을 쓴다. 다른 달 행이 아는 곳이면 이번 답이 모른다고 해도 아는 곳으로 두고 달마다
   * 태그는 비운다. 태그는 PackingTag 순서로 한 번씩만 담는다. 저장 트랜잭션 안에서 여행지를 잠근 뒤 부른다(DestinationProfileStore).
   */
  static Merged merge(TagAnswer answer, Optional<DestinationProfile> sibling) {
    boolean known = answer.known() || sibling.isPresent();
    EnumSet<PackingTag> tags = EnumSet.noneOf(PackingTag.class);
    if (known) {
      sibling.ifPresentOrElse(
          s -> s.getTags().stream().filter(TagPrompt.DESTINATION_TAGS::contains).forEach(tags::add),
          () -> tags.addAll(answer.destinationTags()));
      if (answer.known()) {
        tags.addAll(answer.monthTags());
      }
    }
    return new Merged(known, List.copyOf(tags));
  }

  private static TagLookup found(DestinationProfile profile, Origin origin) {
    // known=false면 태그가 없다(V10 destination_profile_known_ck)
    return profile.getTags().isEmpty() ? new None() : new Ready(profile.getTags(), origin);
  }

  /** 저장된 행은 미리 만들었거나 검토했으면 REVIEWED, 모델이 만든 채 두었으면 CACHED. */
  private static Origin storedOrigin(DestinationProfile profile) {
    return profile.getSource() == DestinationProfile.Source.SEEDED
            || profile.getReviewedAt() != null
        ? Origin.REVIEWED
        : Origin.CACHED;
  }
}
