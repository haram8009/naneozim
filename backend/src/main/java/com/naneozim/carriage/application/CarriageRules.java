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
      LocalDate effectiveDate) {
    CarriageReason reason(CarriageReasonCode code) {
      return new CarriageReason(code, note, sourceUrl, effectiveDate, null, null);
    }
  }

  /** 품목마다 위치별 규칙. 노선을 정한 규칙이 노선 NULL(둘 다) 규칙보다 앞선다. 규칙이 없는 품목은 담지 않는다. */
  Map<Long, Map<ItemLocation, Rule>> forCatalogItems(Collection<Long> catalogIds, Route route) {
    Map<Long, Map<ItemLocation, Rule>> result = new HashMap<>();
    if (catalogIds.isEmpty()) {
      return result;
    }
    List<Map.Entry<Long, Rule>> rows =
        jdbc.sql(
                """
                select catalog_item_id, location, verdict, max_quantity, volume_dependent, note,
                       source_url, effective_date
                from carriage_rule
                where catalog_item_id in (:ids) and (route is null or route = :route)
                order by route nulls first
                """)
            .param("ids", List.copyOf(catalogIds))
            .param("route", route.name())
            .query(
                (rs, i) ->
                    Map.entry(
                        rs.getLong("catalog_item_id"),
                        new Rule(
                            ItemLocation.valueOf(rs.getString("location")),
                            CarriageResult.valueOf(rs.getString("verdict")),
                            rs.getObject("max_quantity", Integer.class),
                            rs.getBoolean("volume_dependent"),
                            rs.getString("note"),
                            rs.getString("source_url"),
                            rs.getObject("effective_date", LocalDate.class))))
            .list();
    // 노선 NULL 규칙이 먼저 오므로 노선을 정한 규칙이 덮어쓴다
    rows.forEach(
        e ->
            result
                .computeIfAbsent(e.getKey(), k -> new EnumMap<>(ItemLocation.class))
                .put(e.getValue().location(), e.getValue()));
    return result;
  }

  /**
   * 짐 하나의 세 위치 판정. 품목과 맞지 않으면 확인 필요, 품목에 규칙이 없으면 검사 불필요. 용량에 따라 다른 규칙은 12/18에는 확인 필요(log 액체 용량 판정).
   * 개수 제한은 같은 품목 수량 합계(totalQuantity)가 넘으면 FORBIDDEN(log 12/12 개수 제한을 넘는 짐).
   */
  static Map<ItemLocation, Verdict> judge(
      Long catalogId, Map<ItemLocation, Rule> rules, long totalQuantity) {
    Map<ItemLocation, Verdict> result = new EnumMap<>(ItemLocation.class);
    Map<ItemLocation, Rule> applicable = rules == null ? Map.of() : rules;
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
      } else if (applicable.isEmpty()) {
        result.put(location, new Verdict(CarriageResult.NOT_REQUIRED, null, null, null, List.of()));
      } else {
        result.put(location, judge(applicable.get(location), prohibited, limit, totalQuantity));
      }
    }
    return result;
  }

  private static Verdict judge(Rule rule, boolean prohibited, Rule limit, long totalQuantity) {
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
    if (rule == null) {
      reasons.add(new CarriageReason(CarriageReasonCode.UNREVIEWED, null, null, null, null, null));
    } else if (rule.volumeDependent()) {
      reasons.add(rule.reason(CarriageReasonCode.CONDITION_REQUIRED));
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
}
