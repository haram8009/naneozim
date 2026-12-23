package com.naneozim.recommendation.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.member.application.Membership;
import com.naneozim.recommendation.application.ModelResult.Success;
import com.naneozim.recommendation.infra.ModelFailure;
import com.naneozim.recommendation.infra.ResponsesRequest;
import com.naneozim.reference.application.Catalog;
import com.naneozim.reference.application.CatalogEntry;
import com.naneozim.reference.domain.CatalogNames;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * 낯선 짐 이름을 품목 사전 안의 후보로 좁힌다(AI·N, ai-packing.md 5장). 판정은 하지 않는다. 실패해도 던지지 않고 상태로 돌려준다(log 12/21 이름
 * 매칭 API). 모델은 트랜잭션 밖에서 부른다.
 *
 * <p>응답 상태별 건수와 저장된 결과 재사용을 Micrometer에 센다. 환경 변수 CATALOG_SUGGESTIONS_ENABLED=false면 이 기능만 OFF다(log
 * 12/21 이름 매칭 지표와 끄기). 여행지 추천은 영향받지 않는다.
 */
@Service
public class CatalogSuggestions {

  static final int MAX_NAME_LENGTH = 20;

  /** {@code unavailableReason}은 FAILED·OFF일 때만 있고 그 밖에는 null이다. */
  public record Result(
      CatalogSuggestionStatus status,
      List<CatalogEntry> candidates,
      boolean keepsDetail,
      AiUnavailableReason unavailableReason) {}

  private final Membership membership;
  private final Catalog catalog;
  private final CatalogSuggestionStore store;
  static final String SUGGESTIONS = "naneozim.ai.catalog.suggestions";
  static final String REUSED = "naneozim.ai.catalog.reused";

  private final ModelCaller model;
  private final MeterRegistry meters;
  private final boolean enabled;

  CatalogSuggestions(
      Membership membership,
      Catalog catalog,
      CatalogSuggestionStore store,
      ModelCaller model,
      MeterRegistry meters,
      @Value("${naneozim.ai.catalog-suggestions.enabled:true}") boolean enabled) {
    this.membership = membership;
    this.catalog = catalog;
    this.store = store;
    this.model = model;
    this.meters = meters;
    this.enabled = enabled;
  }

  public Result suggest(long tripId, long userId, String rawName, boolean externalProcessing) {
    membership.requireMemberId(tripId, userId);
    String name = rawName == null ? "" : rawName.strip();
    if (!externalProcessing || name.isEmpty() || name.length() > MAX_NAME_LENGTH) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    Result result = find(userId, name);
    meters.counter(SUGGESTIONS, "status", result.status().name()).increment();
    return result;
  }

  private record Lookup(long user, String key) {}

  private final java.util.Set<Lookup> running = java.util.concurrent.ConcurrentHashMap.newKeySet();

  private Result find(long userId, String name) {
    var key = new Lookup(userId, CatalogNames.normalize(NameScrubber.scrub(name)));
    if (!running.add(key)) return lookup(userId, name, false);
    try {
      return lookup(userId, name, true);
    } finally {
      running.remove(key);
    }
  }

  private Result lookup(long userId, String name, boolean mayCall) {
    boolean keepsDetail = NameScrubber.hasDetail(name);
    if (!enabled || !model.isEnabled()) {
      return unavailable(ModelFailure.OFF, keepsDetail);
    }
    List<CatalogEntry> entries = catalog.entries();
    Map<Long, CatalogEntry> byId =
        entries.stream().collect(Collectors.toMap(CatalogEntry::id, Function.identity()));
    // 그사이 별칭이 생겼을 수 있다
    Optional<CatalogEntry> matched = catalog.match(name).map(m -> byId.get(m.catalogItemId()));
    if (matched.isPresent()) {
      return new Result(CatalogSuggestionStatus.MATCHED, List.of(matched.get()), keepsDetail, null);
    }
    String scrubbed = NameScrubber.scrub(name);
    String nameKey = CatalogNames.normalize(scrubbed);
    if (nameKey.isEmpty()) {
      return none(keepsDetail);
    }
    CatalogSuggestionStore.Key key =
        new CatalogSuggestionStore.Key(
            nameKey, CatalogPrompt.catalogVersion(entries), CatalogPrompt.PROMPT_VERSION);
    Optional<List<Long>> saved = store.find(key);
    if (saved.isPresent()) {
      // 같은 이름을 다시 찾은 것. 모델을 부르지 않았다
      meters.counter(REUSED).increment();
      return found(saved.get(), byId, keepsDetail);
    }
    if (!mayCall) return unavailable(ModelFailure.OTHER, keepsDetail);
    ModelResult<CatalogAnswer> answer =
        model.call(
            userId,
            new ResponsesRequest(
                CatalogPrompt.INSTRUCTIONS,
                CatalogPrompt.input(scrubbed, entries),
                CatalogPrompt.SCHEMA_NAME,
                CatalogPrompt.SCHEMA,
                CatalogPrompt.MAX_OUTPUT_TOKENS,
                CatalogPrompt.REASONING_EFFORT),
            CatalogAnswer.class,
            Attempt.NAME_MATCH);
    if (answer instanceof ModelResult.Failure<CatalogAnswer> failure) {
      return unavailable(failure.reason(), keepsDetail);
    }
    if (!(answer instanceof Success<CatalogAnswer> success) || success.value().ids() == null) {
      return unavailable(ModelFailure.PARSE_ERROR, keepsDetail);
    }
    // 목록 밖·중복 번호와 넷째부터는 버린다
    List<Long> ids =
        success.value().ids().stream()
            .filter(Objects::nonNull)
            .filter(byId::containsKey)
            .distinct()
            .limit(CatalogPrompt.MAX_CANDIDATES)
            .toList();
    // 답이 실행마다 흔들려, 빈 답을 저장하면 맞는 품목이 있는 이름도 모두에게 계속 비어 보인다
    if (!ids.isEmpty()) {
      store.save(key, ids);
    }
    return found(ids, byId, keepsDetail);
  }

  private static Result found(List<Long> ids, Map<Long, CatalogEntry> byId, boolean keepsDetail) {
    List<CatalogEntry> candidates = ids.stream().map(byId::get).filter(Objects::nonNull).toList();
    return candidates.isEmpty()
        ? none(keepsDetail)
        : new Result(CatalogSuggestionStatus.READY, candidates, keepsDetail, null);
  }

  private static Result none(boolean keepsDetail) {
    return new Result(CatalogSuggestionStatus.NONE, List.of(), keepsDetail, null);
  }

  private static Result unavailable(ModelFailure failure, boolean keepsDetail) {
    return new Result(
        failure.isOff() ? CatalogSuggestionStatus.OFF : CatalogSuggestionStatus.FAILED,
        List.of(),
        keepsDetail,
        AiUnavailableReason.of(failure));
  }
}
