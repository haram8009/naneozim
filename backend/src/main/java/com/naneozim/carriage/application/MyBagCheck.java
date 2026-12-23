package com.naneozim.carriage.application;

import com.naneozim.baggage.application.BaggageService;
import com.naneozim.baggage.domain.BaggageValues;
import com.naneozim.carriage.application.PackedWeights.BagTotals;
import com.naneozim.item.application.MyItems;
import com.naneozim.item.application.OwnItem;
import com.naneozim.item.domain.ItemLocation;
import com.naneozim.item.domain.PackingValues;
import com.naneozim.member.application.Membership;
import com.naneozim.reference.application.Catalog;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 내 가방 검사(S19): 반입 판정, 기내·위탁 합계와 초과, 막는 것과 경고. 본인에게만 준다(NT78). 내 짐과 확정이 같이 쓴다. */
@Service
public class MyBagCheck {

  private final MyItems myItems;
  private final Membership membership;
  private final BaggageService baggage;
  private final CarriageCheck carriage;
  private final PackedWeights weights;
  private final Catalog catalog;
  private final JdbcClient jdbc;

  MyBagCheck(
      MyItems myItems,
      Membership membership,
      BaggageService baggage,
      CarriageCheck carriage,
      PackedWeights weights,
      Catalog catalog,
      JdbcClient jdbc) {
    this.myItems = myItems;
    this.membership = membership;
    this.baggage = baggage;
    this.carriage = carriage;
    this.weights = weights;
    this.catalog = catalog;
    this.jdbc = jdbc;
  }

  /** openapi ConfirmIssueType. 앞의 셋은 막는 것, 나머지는 경고. */
  public enum IssueType {
    BAGGAGE_MISSING,
    WEIGHT_MISSING,
    LOCATION_REQUIRED,
    CARRIAGE_FORBIDDEN,
    CARRIAGE_LIMITED,
    CARRIAGE_NEEDS_REVIEW,
    OVERWEIGHT
  }

  /** 확인할 것. itemId는 짐과 상관없으면(허용량 없음, 초과) null. */
  public record Issue(IssueType type, Long itemId) {}

  /** 기내·위탁 합계(가방 무게 포함)와 허용량을 넘은 만큼(g). */
  public record Bag(int cabinTotalG, int checkedTotalG, int cabinOverG, int checkedOverG) {}

  /** baggage는 허용량이 없으면 null, carriage(짐 ID → 위치별 판정)는 항공편 없음이면 null. */
  public record Result(
      List<OwnItem> items,
      BaggageValues baggage,
      Map<Long, Map<ItemLocation, Verdict>> carriage,
      Bag bag,
      List<Issue> blockers,
      List<Issue> warnings,
      OffsetDateTime confirmedAt) {}

  /** 멤버가 아니면 404 TRIP_NOT_FOUND. */
  @Transactional(readOnly = true)
  public Result check(long tripId, long userId) {
    List<OwnItem> items = myItems.list(tripId, userId);
    long me = membership.requireMemberId(tripId, userId);
    BaggageValues values = baggage.find(me).orElse(null);
    boolean noFlight = values != null && values.noFlight();
    Map<Long, Map<ItemLocation, Verdict>> verdicts =
        noFlight ? null : carriage.judge(tripId, items);
    Bag bag = bag(values, weights.byMember(tripId).getOrDefault(me, new BagTotals(0, 0)));
    OffsetDateTime confirmedAt =
        jdbc.sql("select confirmed_at from member where id = :me")
            .param("me", me)
            .query((rs, i) -> rs.getObject(1, OffsetDateTime.class))
            .list()
            .getFirst();
    List<Issue> blockers = blockers(items, values, noFlight ? Set.of() : restricted(items));
    List<Issue> warnings = warnings(items, verdicts, bag);
    return new Result(items, values, verdicts, bag, blockers, warnings, confirmedAt);
  }

  /** 위탁 허용량이 0이면 가방 무게를 기내에, 아니면 위탁에 더한다(S18). 짐 합계는 PackedWeights, 넘치면 int 최댓값에서 자른다. */
  static Bag bag(BaggageValues values, BagTotals totals) {
    int bagWeight = values == null ? 0 : values.bagWeightG();
    boolean toCabin = values != null && !values.noFlight() && values.checkedAllowanceG() == 0;
    long cabin = totals.cabinTotalG() + (toCabin ? bagWeight : 0L);
    long checked = totals.checkedTotalG() + (toCabin ? 0L : bagWeight);
    Integer cabinAllowance = values == null ? null : values.cabinAllowanceG();
    Integer checkedAllowance = values == null ? null : values.checkedAllowanceG();
    return new Bag(
        clamp(cabin), clamp(checked), over(cabin, cabinAllowance), over(checked, checkedAllowance));
  }

  private static int over(long total, Integer allowance) {
    return allowance == null ? 0 : clamp(Math.max(0, total - allowance));
  }

  private static int clamp(long value) {
    return (int) Math.min(value, Integer.MAX_VALUE);
  }

  /** 허용량 없음, 기내·위탁 짐의 무게 없음, 위험 품목의 위치 미선택(항공편 없음이면 제외)(api.md 막는 것). */
  private static List<Issue> blockers(
      List<OwnItem> items, BaggageValues values, Set<Long> restricted) {
    List<Issue> result = new ArrayList<>();
    if (values == null) {
      result.add(new Issue(IssueType.BAGGAGE_MISSING, null));
    }
    for (OwnItem o : items) {
      PackingValues v = o.values();
      boolean inBag = v.location() == ItemLocation.CABIN || v.location() == ItemLocation.CHECKED;
      if (inBag && v.weightG() == null) {
        result.add(new Issue(IssueType.WEIGHT_MISSING, o.item().getId()));
      }
      Long catalogId = o.item().getCatalogItemId();
      if (v.location() == null && catalogId != null && restricted.contains(catalogId)) {
        result.add(new Issue(IssueType.LOCATION_REQUIRED, o.item().getId()));
      }
    }
    return result;
  }

  /** 지금 위치의 판정이 금지·제한·확인 필요인 짐, 그리고 무게 초과는 하나(log 12/12 무게 초과 경고). */
  private static List<Issue> warnings(
      List<OwnItem> items, Map<Long, Map<ItemLocation, Verdict>> verdicts, Bag bag) {
    List<Issue> result = new ArrayList<>();
    for (OwnItem o : items) {
      ItemLocation location = o.values().location();
      if (verdicts == null || location == null) {
        continue;
      }
      IssueType type =
          switch (verdicts.get(o.item().getId()).get(location).result()) {
            case FORBIDDEN -> IssueType.CARRIAGE_FORBIDDEN;
            case LIMITED -> IssueType.CARRIAGE_LIMITED;
            case NEEDS_REVIEW -> IssueType.CARRIAGE_NEEDS_REVIEW;
            case ALLOWED, NOT_REQUIRED -> null;
          };
      if (type != null) {
        result.add(new Issue(type, o.item().getId()));
      }
    }
    if (bag.cabinOverG() > 0 || bag.checkedOverG() > 0) {
      result.add(new Issue(IssueType.OVERWEIGHT, null));
    }
    return result;
  }

  /** 내 짐에 있는 위험 품목의 ID. 기본 위치(PackingDefaults)와 같은 품목 속성을 본다. */
  private Set<Long> restricted(List<OwnItem> items) {
    return catalog.restricted(
        items.stream()
            .map(o -> o.item().getCatalogItemId())
            .filter(Objects::nonNull)
            .collect(Collectors.toSet()));
  }
}
