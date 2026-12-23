package com.naneozim.carriage.application;

import com.naneozim.baggage.application.BaggageService;
import com.naneozim.baggage.domain.BaggageValues;
import com.naneozim.carriage.application.CarriageRules.Rule;
import com.naneozim.item.application.ItemService;
import com.naneozim.item.application.MyItems;
import com.naneozim.item.application.OwnItem;
import com.naneozim.item.domain.ItemLocation;
import com.naneozim.member.application.Membership;
import com.naneozim.reference.application.Catalog;
import com.naneozim.reference.application.CatalogMatch;
import com.naneozim.trip.domain.Route;
import com.naneozim.trip.domain.TripRepository;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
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

  private final CarriageRules rules;
  private final TripRepository trips;
  private final Membership membership;
  private final MyItems myItems;
  private final Catalog catalog;
  private final BaggageService baggage;

  CarriageCheck(
      CarriageRules rules,
      TripRepository trips,
      Membership membership,
      MyItems myItems,
      Catalog catalog,
      BaggageService baggage) {
    this.rules = rules;
    this.trips = trips;
    this.membership = membership;
    this.myItems = myItems;
    this.catalog = catalog;
    this.baggage = baggage;
  }

  /** 저장 전 판정(openapi CarriagePreviewResponse). carriage는 항공편 없음이면 null. */
  public record Preview(
      boolean catalogMatched,
      Integer estimatedWeightG,
      boolean restricted,
      Map<ItemLocation, Verdict> carriage) {}

  /** 한 멤버의 짐마다 세 위치 판정(짐 ID → 위치 → 판정). items는 그 멤버의 짐 전부여야 개수 합계가 맞다. */
  @Transactional(readOnly = true)
  public Map<Long, Map<ItemLocation, Verdict>> judge(long tripId, List<OwnItem> items) {
    Map<Long, Long> totals = quantities(items, null);
    Map<Long, Map<ItemLocation, Rule>> found =
        rules.forCatalogItems(totals.keySet(), route(tripId));
    return items.stream()
        .collect(
            Collectors.toMap(
                o -> o.item().getId(),
                o -> {
                  Long catalogId = o.item().getCatalogItemId();
                  return CarriageRules.judge(
                      catalogId, found.get(catalogId), totals.getOrDefault(catalogId, 0L));
                }));
  }

  /**
   * 새 이름의 예상 무게와 판정(api.md carriage-preview). 고치는 중인 짐(excludeItemId)은 개수 합계에서 뺀다. 이름이 짐 이름 규칙(앞뒤
   * 공백을 지운 1~20자)에 맞지 않으면 400 INVALID_INPUT, 멤버가 아니면 404. 내 짐 목록, 허용량, 규칙을 한 스냅샷에서 읽는다(#172).
   */
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Preview preview(long tripId, long userId, String name, int quantity, Long excludeItemId) {
    String stripped = ItemService.validName(name);
    List<OwnItem> mine = myItems.list(tripId, userId);
    long me = membership.requireMemberId(tripId, userId);
    Optional<CatalogMatch> match = catalog.match(stripped);
    boolean noFlight = baggage.find(me).map(BaggageValues::noFlight).orElse(false);
    Map<ItemLocation, Verdict> carriage = null;
    if (!noFlight) {
      Long catalogId = match.map(CatalogMatch::catalogItemId).orElse(null);
      Map<ItemLocation, Rule> found =
          catalogId == null
              ? null
              : rules.forCatalogItems(Set.of(catalogId), route(tripId)).get(catalogId);
      long total =
          Math.max(1, quantity) + quantities(mine, excludeItemId).getOrDefault(catalogId, 0L);
      carriage = CarriageRules.judge(catalogId, found, total);
    }
    return new Preview(
        match.isPresent(),
        match.map(CatalogMatch::defaultWeightG).orElse(null),
        match.map(CatalogMatch::restricted).orElse(false),
        carriage);
  }

  /** 아직 저장하지 않은 짐 한 줄. catalogItemId는 품목을 찾지 못했으면 null, excludeItemId는 고치는 중인 짐이 없으면 null. */
  public record Planned(Long catalogItemId, int quantity, Long excludeItemId) {}

  /**
   * 함께 적은 짐들의 판정(S24 자동 분석). 개수 제한은 내 짐과 이 줄들을 모두 합치고, 고치는 중인 짐은 뺀다. 결과는 넘긴 순서대로이고 항공편 없음이면 null이다.
   * 멤버가 아니면 404. {@link #preview}처럼 한 스냅샷에서 읽는다.
   */
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public List<Map<ItemLocation, Verdict>> planned(long tripId, long userId, List<Planned> rows) {
    List<OwnItem> mine = myItems.list(tripId, userId);
    long me = membership.requireMemberId(tripId, userId);
    if (baggage.find(me).map(BaggageValues::noFlight).orElse(false)) {
      return null;
    }
    Set<Long> excluded = rows.stream().map(Planned::excludeItemId).collect(Collectors.toSet());
    Map<Long, Long> totals =
        quantities(mine.stream().filter(o -> !excluded.contains(o.item().getId())).toList(), null);
    Set<Long> catalogIds = new HashSet<>();
    for (Planned row : rows) {
      if (row.catalogItemId() != null) {
        catalogIds.add(row.catalogItemId());
        totals.merge(row.catalogItemId(), (long) row.quantity(), Long::sum);
      }
    }
    Map<Long, Map<ItemLocation, Rule>> found = rules.forCatalogItems(catalogIds, route(tripId));
    return rows.stream()
        .map(Planned::catalogItemId)
        .map(id -> CarriageRules.judge(id, found.get(id), totals.getOrDefault(id, 0L)))
        .toList();
  }

  /** 품목마다 수량 합계. 품목과 맞지 않는 짐은 뺀다. */
  private static Map<Long, Long> quantities(List<OwnItem> items, Long excludeItemId) {
    Map<Long, Long> totals = new HashMap<>();
    for (OwnItem o : items) {
      Long catalogId = o.item().getCatalogItemId();
      if (catalogId != null && !Objects.equals(o.item().getId(), excludeItemId)) {
        totals.merge(catalogId, (long) o.values().quantity(), Long::sum);
      }
    }
    return totals;
  }

  private Route route(long tripId) {
    return trips.findById(tripId).orElseThrow().getRoute();
  }
}
