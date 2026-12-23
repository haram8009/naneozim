package com.naneozim.carriage.application;

import com.naneozim.carriage.application.Verdict.CarriageReason;
import com.naneozim.carriage.application.Verdict.CarriageReasonCode;
import com.naneozim.item.domain.ItemLocation;
import com.naneozim.trip.domain.Route;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * 반입 규칙(carriage_rule)과 판정(data-model 반입 검사 판정). 기준 데이터는 SQL로 직접 고치므로 캐시하지 않는다(api.md 조회 비용). 부르는
 * 쪽의 트랜잭션 안에서 쓴다.
 */
@Component
class CarriageRules {

  private final JdbcClient jdbc;

  CarriageRules(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  record Rule(
      ItemLocation location,
      CarriageResult verdict,
      Integer maxQuantity,
      boolean volumeDependent,
      String note,
      String sourceUrl,
      LocalDate effectiveDate,
      boolean needsManualReview) {
    CarriageReason reason(CarriageReasonCode code) {
      return new CarriageReason(code, note, sourceUrl, effectiveDate, null, null);
    }
  }

  enum Status {
    UNREVIEWED,
    EXEMPT,
    RULED
  }

  record RuleSet(
      Status status, boolean overdue, boolean restricted, Map<ItemLocation, Rule> rules) {}

  // 검토표나 규칙이 없는 품목도 가져온다. 같은 위치는 노선을 지정한 규칙이 공통 규칙을 덮어쓴다.
  Map<Long, RuleSet> forCatalogItems(Collection<Long> catalogIds, Route route) {
    Map<Long, RuleSet> result = new HashMap<>();
    if (catalogIds.isEmpty()) {
      return result;
    }
    jdbc.sql(
            """
        select c.id, is_restricted_item(c.id) as restricted, coalesce(v.status, 'UNREVIEWED') as status,
               v.review_due_at < (current_timestamp at time zone 'Asia/Seoul')::date as overdue,
               r.location, r.verdict, r.max_quantity, r.volume_dependent, r.note,
               r.source_url, r.effective_date, r.scope, r.manual_check_required
        from catalog_item c
        left join carriage_review v on v.catalog_item_id = c.id and v.route = :route
        left join carriage_rule r on r.catalog_item_id = c.id and (r.route is null or r.route = :route)
        where c.id in (:ids)
        order by r.route nulls first
        """)
        .param("ids", List.copyOf(catalogIds))
        .param("route", route.name())
        .query(
            rs -> {
              Status status = Status.valueOf(rs.getString("status"));
              boolean overdue = rs.getBoolean("overdue");
              boolean restricted = rs.getBoolean("restricted");
              RuleSet set =
                  result.computeIfAbsent(
                      rs.getLong("id"),
                      id ->
                          new RuleSet(
                              status, overdue, restricted, new EnumMap<>(ItemLocation.class)));
              if (rs.getString("location") != null) {
                ItemLocation location = ItemLocation.valueOf(rs.getString("location"));
                set.rules()
                    .put(
                        location,
                        new Rule(
                            location,
                            CarriageResult.valueOf(rs.getString("verdict")),
                            rs.getObject("max_quantity", Integer.class),
                            rs.getBoolean("volume_dependent"),
                            rs.getString("note"),
                            rs.getString("source_url"),
                            rs.getObject("effective_date", LocalDate.class),
                            !"GENERAL".equals(rs.getString("scope"))
                                || rs.getBoolean("manual_check_required")));
              }
            });
    return result;
  }

  static Map<ItemLocation, Verdict> judge(Long catalogId, RuleSet set, long totalQuantity) {
    Map<ItemLocation, Verdict> result = new EnumMap<>(ItemLocation.class);
    Map<ItemLocation, Rule> applicable = set == null ? Map.of() : set.rules();
    boolean prohibited =
        applicable.size() == ItemLocation.values().length
            && applicable.values().stream().allMatch(r -> r.verdict() == CarriageResult.FORBIDDEN);
    // 현재 개수 한도는 위치와 무관하게 품목 전체에 걸린다. 위탁 금지와 따로 근거를 남긴다.
    Rule limit =
        applicable.values().stream()
            .filter(r -> r.maxQuantity() != null && totalQuantity > r.maxQuantity())
            .min(Comparator.comparing(Rule::maxQuantity).thenComparing(Rule::location))
            .orElse(null);
    for (ItemLocation location : ItemLocation.values()) {
      if (catalogId == null) {
        result.put(location, Verdict.review(CarriageReasonCode.UNMATCHED));
      } else if (set == null) {
        result.put(location, Verdict.review(CarriageReasonCode.UNREVIEWED));
      } else if (applicable.isEmpty() && set.status() == Status.EXEMPT) {
        result.put(
            location,
            set.overdue()
                ? Verdict.review(CarriageReasonCode.REVIEW_OVERDUE)
                : new Verdict(CarriageResult.NOT_REQUIRED, null, null, null, List.of()));
      } else {
        result.put(
            location, judge(set, applicable.get(location), prohibited, limit, totalQuantity));
      }
    }
    return result;
  }

  private static Verdict judge(
      RuleSet set, Rule rule, boolean prohibited, Rule limit, long totalQuantity) {
    List<CarriageReason> reasons = new ArrayList<>();
    boolean forbidden = rule != null && rule.verdict() == CarriageResult.FORBIDDEN;
    if (forbidden) {
      reasons.add(
          rule.reason(
              prohibited ? CarriageReasonCode.PROHIBITED : CarriageReasonCode.INVALID_LOCATION));
    }
    if (limit != null) {
      reasons.add(
          new CarriageReason(
              CarriageReasonCode.QUANTITY_EXCEEDED,
              limit.note(),
              limit.sourceUrl(),
              limit.effectiveDate(),
              totalQuantity,
              limit.maxQuantity()));
    }
    if (rule != null && rule.volumeDependent()) {
      reasons.add(rule.reason(CarriageReasonCode.CONDITION_REQUIRED));
    }
    if (rule == null || set.status() != Status.RULED) {
      reasons.add(reviewReason(rule, CarriageReasonCode.UNREVIEWED));
    }
    if (rule != null && rule.needsManualReview()) {
      reasons.add(rule.reason(CarriageReasonCode.OUT_OF_SCOPE));
    } else if (limit != null && limit.needsManualReview()) {
      reasons.add(limit.reason(CarriageReasonCode.OUT_OF_SCOPE));
    }
    if (set.overdue()) {
      reasons.add(reviewReason(rule, CarriageReasonCode.REVIEW_OVERDUE));
    }
    if (reasons.isEmpty()) {
      return new Verdict(
          rule.verdict(), rule.note(), rule.sourceUrl(), rule.effectiveDate(), List.of());
    }
    CarriageReason first = reasons.getFirst();
    CarriageResult result =
        forbidden || limit != null ? CarriageResult.FORBIDDEN : CarriageResult.NEEDS_REVIEW;
    return new Verdict(
        result, first.note(), first.sourceUrl(), first.effectiveDate(), List.copyOf(reasons));
  }

  private static CarriageReason reviewReason(Rule rule, CarriageReasonCode code) {
    return rule == null
        ? new CarriageReason(code, null, null, null, null, null)
        : rule.reason(code);
  }
}
