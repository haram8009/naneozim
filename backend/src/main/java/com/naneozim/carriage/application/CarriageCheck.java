package com.naneozim.carriage.application;

import com.naneozim.baggage.application.BaggageService;
import com.naneozim.baggage.domain.BaggageValues;
import com.naneozim.carriage.application.CarriageRules.Load;
import com.naneozim.carriage.application.CarriageRules.Rule;
import com.naneozim.carriage.application.CarriageRules.RuleSet;
import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.item.application.ItemService;
import com.naneozim.item.application.MyItems;
import com.naneozim.item.application.OwnItem;
import com.naneozim.item.application.PackingDefaults;
import com.naneozim.item.application.SaveCarriage.Subject;
import com.naneozim.item.domain.ConditionValues;
import com.naneozim.item.domain.ItemLocation;
import com.naneozim.item.domain.ItemRepository;
import com.naneozim.item.domain.SharedItem;
import com.naneozim.member.application.Membership;
import com.naneozim.reference.application.Catalog;
import com.naneozim.reference.application.CatalogMatch;
import com.naneozim.trip.domain.Route;
import com.naneozim.trip.domain.TripRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 반입 검사(GLOSSARY CarriageCheck, S10). 짐 × 위치 × 노선으로 판정하고, 개수 제한은 내 짐(분류와 관계없이)의 같은 품목 수량을
 * 합친다(NT29). 결과는 본인에게만 보인다(NT78).
 */
@Service
public class CarriageCheck {

  private static final List<ItemLocation> LOCATIONS = List.of(ItemLocation.values());

  /** 실을 수 있다고 확인된 판정. 확인 필요는 넣지 않는다. */
  private static final Set<CarriageResult> ALLOWED =
      EnumSet.of(CarriageResult.ALLOWED, CarriageResult.LIMITED, CarriageResult.NOT_REQUIRED);

  private final CarriageRules rules;
  private final TripRepository trips;
  private final Membership membership;
  private final MyItems myItems;
  private final ItemRepository items;
  private final Catalog catalog;
  private final BaggageService baggage;
  private final PackingDefaults defaults;

  CarriageCheck(
      CarriageRules rules,
      TripRepository trips,
      Membership membership,
      MyItems myItems,
      ItemRepository items,
      Catalog catalog,
      BaggageService baggage,
      PackingDefaults defaults) {
    this.rules = rules;
    this.trips = trips;
    this.membership = membership;
    this.myItems = myItems;
    this.items = items;
    this.catalog = catalog;
    this.baggage = baggage;
    this.defaults = defaults;
  }

  /**
   * 저장 전 판정(openapi CarriagePreviewResponse). carriage는 항공편 없음이면 null, defaultLocation은 위험 품목이면
   * null.
   */
  public record Preview(
      boolean catalogMatched,
      Integer estimatedWeightG,
      boolean restricted,
      Map<ItemLocation, Verdict> carriage,
      ItemLocation defaultLocation) {}

  /** 세 위치 판정은 안내에 그대로 쓰고, 현재 위치에서 입력 조건을 충족한 짐은 확정 때 다시 묻지 않는다. */
  record BagVerdicts(Map<Long, Map<ItemLocation, Verdict>> byItem, Set<Long> satisfied) {}

  @Transactional(readOnly = true)
  BagVerdicts judge(long tripId, List<OwnItem> items) {
    List<Packed> all = packed(items, Set.of());
    Map<Long, RuleSet> found = rules(all, tripId);
    List<Map<ItemLocation, Verdict>> verdicts = judge(all, all, found);
    Map<Long, Map<ItemLocation, Verdict>> result = new HashMap<>();
    Set<Long> satisfied = new HashSet<>();
    for (int i = 0; i < items.size(); i++) {
      long id = items.get(i).item().getId();
      Map<ItemLocation, Verdict> byLocation = verdicts.get(i);
      result.put(id, byLocation);
      Packed item = all.get(i);
      ItemLocation location = item.location();
      if (location != null && byLocation.get(location).result() == CarriageResult.LIMITED) {
        // 조건 누락·초과·별도 승인 필요는 LIMITED가 아니다. 이 위치에서 실제로 검사한 입력이 있어야 한다.
        Rule rule = found.get(item.catalogId()).rules().get(location);
        if (rule.conditions().stream().anyMatch(c -> c.appliesTo(item.conditions()))) {
          satisfied.add(id);
        }
      }
    }
    return new BagVerdicts(result, satisfied);
  }

  /**
   * 새 이름의 예상 무게와 판정(api.md carriage-preview). 고치는 중인 짐(excludeItemId)은 개수 합계에서 뺀다. 이름이 짐 이름 규칙(앞뒤
   * 공백을 지운 1~20자)에 맞지 않으면 400 INVALID_INPUT, 멤버가 아니면 404. 내 짐 목록, 허용량, 규칙을 한 스냅샷에서 읽는다(#172).
   */
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Preview preview(long tripId, long userId, String name, int quantity, Long excludeItemId) {
    long me = membership.requireMemberId(tripId, userId);
    Optional<CatalogMatch> match = catalog.match(ItemService.validName(name));
    Long catalogId = match.map(CatalogMatch::catalogItemId).orElse(null);
    List<Judged> judged =
        judgePlanned(
            tripId, userId, List.of(new Planned(catalogId, Math.max(1, quantity), excludeItemId)));
    return new Preview(
        match.isPresent(),
        match.map(CatalogMatch::defaultWeightG).orElse(null),
        match.map(CatalogMatch::restricted).orElse(false),
        judged == null ? null : judged.getFirst().carriage(),
        defaults.ownLocation(me, catalogId));
  }

  /**
   * 아직 저장하지 않은 짐 한 줄. catalogItemId는 품목을 찾지 못했으면 null, excludeItemId는 고치는 중인 짐이 없으면 null, location은
   * 정하지 않았으면 null, conditions는 아는 조건이 없으면 null.
   */
  public record Planned(
      Long catalogItemId,
      int quantity,
      Long excludeItemId,
      ItemLocation location,
      ConditionValues conditions) {

    public Planned(Long catalogItemId, int quantity, Long excludeItemId) {
      this(catalogItemId, quantity, excludeItemId, null, null);
    }
  }

  /**
   * 함께 적은 짐들의 판정(S24 자동 분석). 개수 제한은 내 짐과 이 줄들을 모두 합치고, 고치는 중인 짐은 뺀다. 결과는 넘긴 순서대로이고 항공편 없음이면 null이다.
   * 멤버가 아니면 404. {@link #preview}처럼 한 스냅샷에서 읽는다.
   */
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public List<Map<ItemLocation, Verdict>> planned(long tripId, long userId, List<Planned> rows) {
    List<Judged> judged = judgePlanned(tripId, userId, rows);
    return judged == null ? null : judged.stream().map(Judged::carriage).toList();
  }

  /** 저장 전 확인의 한 줄(openapi ItemValidationRow). catalogItemId는 고른 품목이고 없으면 이름으로 찾는다. */
  public record Draft(
      String name,
      Long catalogItemId,
      int quantity,
      Long excludeItemId,
      ItemLocation location,
      ConditionValues conditions) {}

  /**
   * 저장 전 확인의 결과(openapi ItemValidation).
   *
   * @param savable 저장하면 CARRIAGE_PROHIBITED로 막히지 않는지
   * @param carriage 항공편 없음이면 null
   * @param ruleVersion 품목과 맞지 않으면 null
   * @param defaultLocation 위치를 정하지 않고 저장하면 들어가는 위치. 위험 품목이면 null
   */
  public record Validation(
      boolean savable,
      Map<ItemLocation, Verdict> carriage,
      List<String> findings,
      List<ItemLocation> allowedLocations,
      List<ConditionField> conditionFields,
      List<ConditionField> requiredFields,
      Integer ruleVersion,
      ItemLocation defaultLocation) {}

  /**
   * 적은 짐들을 부른 사람이 챙긴다고 보고 저장 전에 확인한다(S25, api.md item-validations). 결과는 저장 권한이 아니며 저장할 때 다시 본다. 합산과
   * 스냅샷은 {@link #planned}와 같다. 이름이 규칙에 맞지 않거나 고른 품목이 사전에 없으면 400.
   */
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public List<Validation> validate(long tripId, long userId, List<Draft> drafts) {
    long me = membership.requireMemberId(tripId, userId);
    List<Planned> rows =
        drafts.stream()
            .map(
                d ->
                    new Planned(
                        catalogId(d),
                        d.quantity(),
                        d.excludeItemId(),
                        d.location(),
                        d.conditions()))
            .toList();
    List<Judged> judged = judgePlanned(tripId, userId, rows);
    boolean checked = flies(me);
    Map<Long, ItemLocation> locations =
        defaults.ownLocations(me, rows.stream().map(Planned::catalogItemId).toList());
    List<Validation> result = new ArrayList<>();
    for (int i = 0; i < rows.size(); i++) {
      ItemLocation location = locations.get(rows.get(i).catalogItemId());
      result.add(
          judged == null
              ? new Validation(
                  true, null, List.of(), LOCATIONS, List.of(), List.of(), null, location)
              : validation(
                  rows.get(i),
                  judged.get(i),
                  checked,
                  prohibitedNow(tripId, userId, me, rows.get(i)),
                  location));
    }
    return result;
  }

  /** 고치는 중인 짐이 이미 전면 금지인지. 그런 짐의 수정은 막지 않는다({@link #newlyProhibited}). 남의 개인 짐은 없는 짐과 같다. */
  private boolean prohibitedNow(long tripId, long userId, long me, Planned row) {
    if (row.excludeItemId() == null) {
      return false;
    }
    // 내가 챙기지 않는 공용 짐도 고칠 수 있다
    Optional<OwnItem> now =
        myItems.list(tripId, userId).stream()
            .filter(o -> o.item().getId().equals(row.excludeItemId()))
            .findFirst()
            .or(
                () ->
                    items
                        .findVisible(row.excludeItemId(), tripId, me)
                        .filter(SharedItem.class::isInstance)
                        .map(i -> new OwnItem(i, ((SharedItem) i).getValues())));
    Long id = now.map(o -> o.item().getCatalogItemId()).orElse(null);
    return id != null
        && CarriageRules.prohibited(
            rules.forCatalogItems(List.of(id), route(tripId)).get(id),
            now.get().values().conditions());
  }

  private Long catalogId(Draft draft) {
    String name = ItemService.validName(draft.name());
    if (draft.catalogItemId() != null) {
      return catalog
          .byId(draft.catalogItemId())
          .map(CatalogMatch::catalogItemId)
          .orElseThrow(() -> ApiException.of(ErrorCode.INVALID_INPUT));
    }
    return catalog.match(name).map(CatalogMatch::catalogItemId).orElse(null);
  }

  private static Validation validation(
      Planned row, Judged judged, boolean checked, boolean already, ItemLocation defaultLocation) {
    ItemLocation chosen = row.location();
    Map<ItemLocation, Rule> found = judged.set() == null ? Map.of() : judged.set().rules();
    // 위치를 정했으면 그 위치가 묻는 것만, 아니면 실을 수 있는 위치들이 묻는 것을 모은다
    List<Condition> asked =
        found.values().stream()
            .filter(r -> chosen == null || r.location() == chosen)
            .flatMap(r -> r.conditions().stream())
            .toList();
    return new Validation(
        !checked || already || !CarriageRules.prohibited(judged.set(), row.conditions()),
        judged.carriage(),
        findings(judged.carriage(), chosen),
        LOCATIONS.stream()
            .filter(l -> ALLOWED.contains(judged.carriage().get(l).result()))
            .toList(),
        fields(asked, c -> c.fields(row.conditions())),
        fields(asked, c -> c.missingFields(row.conditions())),
        judged.set() == null ? null : judged.set().version(),
        defaultLocation);
  }

  private static List<ConditionField> fields(
      List<Condition> conditions, Function<Condition, List<ConditionField>> of) {
    return conditions.stream().flatMap(c -> of.apply(c).stream()).distinct().sorted().toList();
  }

  /**
   * after가 전면 금지이고 before(새 짐이면 null)는 아니면 위치별 판정을, 아니면 빈 값을 준다(PRD 3-B 저장 차단). 허용량을 정하지 않았거나 항공편
   * 없음인 사람의 짐은 막지 않는다. 남의 짐일 수 있어 수량 합계는 넣지 않는다.
   */
  @Transactional(readOnly = true)
  public Optional<Map<ItemLocation, Verdict>> newlyProhibited(
      long tripId, Long carrierMemberId, Subject before, Subject after) {
    if (carrierMemberId == null || after.catalogItemId() == null || !flies(carrierMemberId)) {
      return Optional.empty();
    }
    Set<Long> ids = new HashSet<>(Set.of(after.catalogItemId()));
    if (before != null && before.catalogItemId() != null) {
      ids.add(before.catalogItemId());
    }
    Map<Long, RuleSet> found = rules.forCatalogItems(ids, route(tripId));
    RuleSet set = found.get(after.catalogItemId());
    boolean already =
        before != null
            && CarriageRules.prohibited(found.get(before.catalogItemId()), before.conditions());
    if (already || !CarriageRules.prohibited(set, after.conditions())) {
      return Optional.empty();
    }
    return Optional.of(
        CarriageRules.judge(
            after.catalogItemId(), set, new Load(0, 0, after.conditions(), Map.of())));
  }

  /** 내 짐의 최신 사유 코드(openapi SavedItemResponse.findings). 내가 챙기는 짐이 아니면 담지 않고, 항공편 없음이면 비어 있다. */
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Map<Long, List<String>> findings(long tripId, long userId, Collection<Long> itemIds) {
    List<OwnItem> mine = myItems.list(tripId, userId);
    List<OwnItem> asked = mine.stream().filter(o -> itemIds.contains(o.item().getId())).toList();
    if (asked.isEmpty() || noFlight(membership.requireMemberId(tripId, userId))) {
      return Map.of();
    }
    Map<Long, Map<ItemLocation, Verdict>> verdicts = judge(tripId, mine).byItem();
    Map<Long, List<String>> result = new HashMap<>();
    for (OwnItem own : asked) {
      long id = own.item().getId();
      result.put(id, findings(verdicts.get(id), own.values().location()));
    }
    return result;
  }

  /** 정한 위치의 사유. 위치 미정이면 어느 위치를 골라도 남는 사유만. */
  private static List<String> findings(Map<ItemLocation, Verdict> carriage, ItemLocation chosen) {
    if (chosen != null) {
      return codes(carriage.get(chosen));
    }
    List<String> common = new ArrayList<>(codes(carriage.get(ItemLocation.CABIN)));
    carriage.values().forEach(v -> common.retainAll(codes(v)));
    return common;
  }

  private static List<String> codes(Verdict verdict) {
    return verdict.reasons().stream().map(r -> r.code().name()).distinct().toList();
  }

  /** 합산에 쓰는 짐 한 줄. */
  private record Packed(
      Long catalogId, int quantity, ItemLocation location, ConditionValues conditions) {}

  /** set은 품목과 맞지 않으면 null. */
  private record Judged(Map<ItemLocation, Verdict> carriage, RuleSet set) {}

  /** 내 짐에서 고치는 중인 짐을 빼고 이 줄들을 더해 판정한다. 항공편 없음이면 null. */
  private List<Judged> judgePlanned(long tripId, long userId, List<Planned> rows) {
    List<OwnItem> mine = myItems.list(tripId, userId);
    if (noFlight(membership.requireMemberId(tripId, userId))) {
      return null;
    }
    List<Packed> targets =
        rows.stream()
            .map(r -> new Packed(r.catalogItemId(), r.quantity(), r.location(), r.conditions()))
            .toList();
    List<Packed> all =
        packed(mine, rows.stream().map(Planned::excludeItemId).collect(Collectors.toSet()));
    all.addAll(targets);
    Map<Long, RuleSet> found = rules(all, tripId);
    List<Map<ItemLocation, Verdict>> verdicts = judge(all, targets, found);
    List<Judged> result = new ArrayList<>();
    for (int i = 0; i < targets.size(); i++) {
      result.add(new Judged(verdicts.get(i), found.get(targets.get(i).catalogId())));
    }
    return result;
  }

  /** all은 합산할 짐 전부이고 targets를 포함한다. 결과는 targets 순서대로. */
  private static List<Map<ItemLocation, Verdict>> judge(
      List<Packed> all, List<Packed> targets, Map<Long, RuleSet> found) {
    Map<Long, Long> quantities = new HashMap<>();
    Map<String, Long> totalMl = new HashMap<>();
    for (Packed p : all) {
      if (p.catalogId() != null) {
        quantities.merge(p.catalogId(), (long) p.quantity(), Long::sum);
      }
      ownMl(p, found).forEach((key, ml) -> totalMl.merge(key, ml, Long::sum));
    }
    return targets.stream()
        .map(
            p -> {
              Map<String, Long> others = new HashMap<>(totalMl);
              ownMl(p, found).forEach((key, ml) -> others.merge(key, -ml, Long::sum));
              return CarriageRules.judge(
                  p.catalogId(),
                  found.get(p.catalogId()),
                  new Load(
                      quantities.getOrDefault(p.catalogId(), 0L),
                      p.quantity(),
                      p.conditions(),
                      others));
            })
        .toList();
  }

  /** 지금 위치에서 합산 키마다 이 짐이 더하는 용량. 위치 미정이나 용량을 모르는 짐은 더하지 않는다. */
  private static Map<String, Long> ownMl(Packed p, Map<Long, RuleSet> found) {
    RuleSet set = found.get(p.catalogId());
    Rule rule = set == null || p.location() == null ? null : set.rules().get(p.location());
    Map<String, Long> result = new HashMap<>();
    if (rule != null) {
      for (Condition c : rule.conditions()) {
        Long ml = c.ownMl(p.conditions(), p.quantity());
        if (ml != null) {
          result.put(c.totalKey(), ml);
        }
      }
    }
    return result;
  }

  private static List<Packed> packed(List<OwnItem> items, Set<Long> excluded) {
    return items.stream()
        .filter(o -> !excluded.contains(o.item().getId()))
        .map(
            o ->
                new Packed(
                    o.item().getCatalogItemId(),
                    o.values().quantity(),
                    o.values().location(),
                    o.values().conditions()))
        .collect(Collectors.toCollection(ArrayList::new));
  }

  private Map<Long, RuleSet> rules(List<Packed> items, long tripId) {
    Set<Long> ids =
        items.stream().map(Packed::catalogId).filter(Objects::nonNull).collect(Collectors.toSet());
    return rules.forCatalogItems(ids, route(tripId));
  }

  private boolean noFlight(long memberId) {
    return baggage.find(memberId).map(BaggageValues::noFlight).orElse(false);
  }

  /** 비행기를 탄다고 정했는지. 허용량을 정하지 않았으면 아직 모르는 것이라 아니다. */
  private boolean flies(long memberId) {
    return baggage.find(memberId).map(b -> !b.noFlight()).orElse(false);
  }

  Route route(long tripId) {
    return trips.findById(tripId).orElseThrow().getRoute();
  }
}
