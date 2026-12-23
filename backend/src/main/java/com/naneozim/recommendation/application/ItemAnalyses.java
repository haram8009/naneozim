package com.naneozim.recommendation.application;

import com.naneozim.carriage.application.CarriageCheck;
import com.naneozim.carriage.application.CarriageCheck.Planned;
import com.naneozim.carriage.application.Verdict;
import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.item.application.ItemService;
import com.naneozim.item.domain.ItemLocation;
import com.naneozim.member.application.Membership;
import com.naneozim.reference.application.Catalog;
import com.naneozim.reference.application.CatalogMatch;
import com.naneozim.reference.domain.CatalogNames;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

/**
 * 적은 짐 이름의 자동 분석(S24, F-03-02~06). 한 줄이든 여러 줄이든 같은 결과를 준다. 품목 사전·별칭으로 찾고, 없는 이름만 {@link
 * ItemEstimates}로 넘긴다. 반입 판정은 AI 답을 쓰지 않고 {@link CarriageCheck}가 한다. 저장하는 것은 없다.
 */
@Service
public class ItemAnalyses {

  static final String ANALYSES = "naneozim.ai.item.analyses";

  // 단독 배터리는 모델이 무게만 돌려줘도 검사한다. 기기명에 들어간 '배터리'까지 잡지 않는다.
  private static final Pattern BATTERY =
      Pattern.compile("(?:보조|휴대용|여분|리튬)?배터리(?:[0-9]+(?:\\.[0-9]+)?(?:mah|ah|wh))?");
  private static final Pattern ACCESSORY =
      Pattern.compile("(?:케이스|파우치|커버|보관함|충전기|충전선|케이블|거치대|보호캡|내장기기)(?:[0-9].*)?$");

  /** 화면이 적은 한 줄. excludeItemId는 고치는 중인 짐이 없으면 null. */
  public record Line(String clientRowId, String name, int quantity, Long excludeItemId) {}

  /**
   * 한 줄의 결과. match는 MATCHED일 때만, availability는 항공편 없음이면 null, unavailableReason은 AI 결과를 주지 못했을 때만
   * 있다.
   */
  public record Result(
      String clientRowId,
      ItemAnalysisStatus status,
      CatalogMatch match,
      CatalogMatch cautionItem,
      List<CatalogMatch> candidates,
      Integer unitWeightG,
      WeightSource weightSource,
      boolean keepsDetail,
      Map<ItemLocation, Verdict> availability,
      AiUnavailableReason unavailableReason) {}

  /** 한 줄의 이름. key는 사전과 맞출 정규화한 이름, scrubbed는 민감정보를 지운 이름, scrubbedKey는 그것을 정규화한 것. */
  private record Name(String text, String key, String scrubbed, String scrubbedKey) {

    static Name of(String raw) {
      String text = ItemService.validName(raw);
      // PostgreSQL은 NUL이 든 문자열을 받지 않는다
      if (text.indexOf('\0') >= 0) {
        throw ApiException.of(ErrorCode.INVALID_INPUT);
      }
      String scrubbed = NameScrubber.scrubKeepingMeasures(text);
      return new Name(
          text, CatalogNames.normalize(text), scrubbed, CatalogNames.normalize(scrubbed));
    }
  }

  private final Membership membership;
  private final Catalog catalog;
  private final ItemEstimates estimates;
  private final CarriageCheck carriage;
  private final MeterRegistry meters;

  ItemAnalyses(
      Membership membership,
      Catalog catalog,
      ItemEstimates estimates,
      CarriageCheck carriage,
      MeterRegistry meters) {
    this.membership = membership;
    this.catalog = catalog;
    this.estimates = estimates;
    this.carriage = carriage;
    this.meters = meters;
  }

  /** 결과는 넘긴 순서대로다. 멤버가 아니거나 분석하는 사이 나갔으면 404, 이름이나 줄 ID가 규칙에 맞지 않으면 400. */
  public List<Result> analyze(long tripId, long userId, List<Line> lines) {
    membership.requireMemberId(tripId, userId);
    if (lines.stream().map(Line::clientRowId).distinct().count() != lines.size()) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    List<Name> names = lines.stream().map(line -> Name.of(line.name())).toList();
    List<String> lookup = new ArrayList<>(names.stream().map(Name::text).toList());
    if (names.stream().anyMatch(n -> BATTERY.matcher(n.key()).matches())) {
      lookup.add("보조배터리");
    }
    Map<String, CatalogMatch> matches = catalog.matchAll(lookup);

    Map<String, String> unknown = new LinkedHashMap<>();
    for (Name name : names) {
      if (!matches.containsKey(name.key()) && !name.scrubbedKey().isEmpty()) {
        unknown.putIfAbsent(name.scrubbedKey(), name.scrubbed());
      }
    }
    Map<String, ItemEstimate> estimated =
        estimates.find(userId, unknown, lines.size() == 1 ? Attempt.TEXT : Attempt.BATCH);
    Map<Long, CatalogMatch> candidates =
        catalog.byIds(
            estimated.values().stream()
                .flatMap(e -> Stream.concat(e.ids().stream(), Stream.ofNullable(e.cautionItemId())))
                .toList());

    List<CatalogMatch> cautions = new ArrayList<>();
    List<Planned> planned = new ArrayList<>();
    for (int i = 0; i < lines.size(); i++) {
      Name name = names.get(i);
      CatalogMatch match = matches.get(name.key());
      CatalogMatch caution =
          match == null
              ? caution(name, estimated.get(name.scrubbedKey()), matches, candidates)
              : null;
      cautions.add(caution);
      if (match == null) match = caution;
      Line line = lines.get(i);
      planned.add(
          new Planned(
              match == null ? null : match.catalogItemId(), line.quantity(), line.excludeItemId()));
    }
    // 외부 답을 기다린 뒤에 읽어 최신 짐과 규칙으로 판정하고, 그 사이 나간 멤버를 거른다
    List<Map<ItemLocation, Verdict>> verdicts = carriage.planned(tripId, userId, planned);

    List<Result> results = new ArrayList<>();
    for (int i = 0; i < lines.size(); i++) {
      Name name = names.get(i);
      Result result =
          result(
              lines.get(i).clientRowId(),
              name,
              matches.get(name.key()),
              verdicts == null ? null : cautions.get(i),
              estimated.getOrDefault(name.scrubbedKey(), ItemEstimate.of(List.of(), null)),
              candidates,
              verdicts == null ? null : verdicts.get(i));
      meters.counter(ANALYSES, "status", result.status().name()).increment();
      results.add(result);
    }
    return results;
  }

  /** 이 계정의 최근 분석 결과를 서버 메모리에서 지운다. 탈퇴를 커밋한 뒤 부른다. */
  public void forget(long userId) {
    estimates.forget(userId);
  }

  /** 일반 후보는 자동으로 적용하지 않는다. 서버가 위험 품목으로 관리하는 번호만 반입 검사에 쓴다. */
  private static CatalogMatch caution(
      Name name,
      ItemEstimate estimate,
      Map<String, CatalogMatch> matches,
      Map<Long, CatalogMatch> candidates) {
    if (ACCESSORY.matcher(name.key()).find()) return null;
    CatalogMatch item = null;
    if (BATTERY.matcher(name.key()).matches()) {
      item = matches.get("보조배터리");
    } else if (estimate != null && estimate.cautionItemId() != null) {
      item = candidates.get(estimate.cautionItemId());
    }
    return item != null && item.restricted() ? item : null;
  }

  private static Result result(
      String clientRowId,
      Name name,
      CatalogMatch match,
      CatalogMatch caution,
      ItemEstimate estimate,
      Map<Long, CatalogMatch> candidates,
      Map<ItemLocation, Verdict> availability) {
    boolean keepsDetail = NameScrubber.hasDetail(name.text());
    if (match != null) {
      return new Result(
          clientRowId,
          ItemAnalysisStatus.MATCHED,
          match,
          null,
          List.of(),
          match.defaultWeightG(),
          WeightSource.CATALOG,
          keepsDetail,
          availability,
          null);
    }
    return new Result(
        clientRowId,
        caution != null && estimate.status() == ItemAnalysisStatus.NONE
            ? ItemAnalysisStatus.READY
            : estimate.status(),
        null,
        caution,
        estimate.ids().stream().map(candidates::get).filter(Objects::nonNull).toList(),
        estimate.unitWeightG(),
        estimate.unitWeightG() == null ? WeightSource.UNKNOWN : WeightSource.AI,
        keepsDetail,
        availability,
        estimate.unavailableReason());
  }
}
