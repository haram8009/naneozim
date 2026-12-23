package com.naneozim.carriage.application;

import com.naneozim.carriage.application.Verdict.CarriageReason;
import com.naneozim.carriage.application.Verdict.CarriageReasonCode;
import com.naneozim.item.domain.ConditionValues;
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
      boolean needsManualReview,
      List<Condition> conditions) {

    /** 입력으로 볼 조건이 없는 규칙. */
    Rule(
        ItemLocation location,
        CarriageResult verdict,
        Integer maxQuantity,
        boolean volumeDependent,
        String note,
        String sourceUrl,
        LocalDate effectiveDate,
        boolean needsManualReview) {
      this(
          location,
          verdict,
          maxQuantity,
          volumeDependent,
          note,
          sourceUrl,
          effectiveDate,
          needsManualReview,
          List.of());
    }

    CarriageReason reason(CarriageReasonCode code) {
      return new CarriageReason(code, note, sourceUrl, effectiveDate, null, null);
    }
  }

  enum Status {
    UNREVIEWED,
    EXEMPT,
    RULED
  }

  /** version은 품목·노선의 규칙 버전(carriage_review.rule_version). */
  record RuleSet(Status status, boolean overdue, Map<ItemLocation, Rule> rules, int version) {

    RuleSet(Status status, boolean overdue, Map<ItemLocation, Rule> rules) {
      this(status, overdue, rules, 1);
    }
  }

  /**
   * 판정에 넣는 짐의 값.
   *
   * @param totalQuantity 같은 품목의 내 짐 수량 합계(이 짐 포함)
   * @param conditions 아는 조건이 없으면 null
   * @param otherMl 합산 키마다 이 짐을 뺀 내 짐의 용량 합계
   */
  record Load(
      long totalQuantity, int quantity, ConditionValues conditions, Map<String, Long> otherMl) {}

  // 검토표나 규칙이 없는 품목도 가져온다. 같은 위치는 노선을 지정한 규칙이 공통 규칙을 덮어쓴다.
  Map<Long, RuleSet> forCatalogItems(Collection<Long> catalogIds, Route route) {
    Map<Long, RuleSet> result = new HashMap<>();
    if (catalogIds.isEmpty()) {
      return result;
    }
    Map<Long, List<Condition>> byRule = new HashMap<>();
    jdbc.sql(
            """
        select c.id, r.id as rule_id, coalesce(v.rule_version, 1) as rule_version,
               coalesce(v.status, 'UNREVIEWED') as status,
               v.review_due_at < (current_timestamp at time zone 'Asia/Seoul')::date as overdue,
               r.location, r.verdict, r.max_quantity, r.volume_dependent, r.note,
               r.source_url, r.effective_date, r.scope,
               r.manual_check_required or exists (
                 select 1 from carriage_rule_condition k
                 where k.carriage_rule_id = r.id and k.always_review) as manual_check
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
              int version = rs.getInt("rule_version");
              RuleSet set =
                  result.computeIfAbsent(
                      rs.getLong("id"),
                      id ->
                          new RuleSet(status, overdue, new EnumMap<>(ItemLocation.class), version));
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
                                || rs.getBoolean("manual_check"),
                            byRule.computeIfAbsent(
                                rs.getLong("rule_id"), id -> new ArrayList<>())));
              }
            });
    readConditions(byRule);
    return result;
  }

  private void readConditions(Map<Long, List<Condition>> byRule) {
    if (byRule.isEmpty()) {
      return;
    }
    jdbc.sql("select * from carriage_rule_condition where carriage_rule_id in (:ids) order by id")
        .param("ids", List.copyOf(byRule.keySet()))
        .query(
            rs -> {
              String appliesTo = rs.getString("applies_to");
              byRule
                  .get(rs.getLong("carriage_rule_id"))
                  .add(
                      new Condition(
                          ConditionField.valueOf(rs.getString("input")),
                          appliesTo == null ? null : Condition.Kind.valueOf(appliesTo),
                          rs.getBigDecimal("max_value"),
                          rs.getBigDecimal("review_over"),
                          rs.getString("total_key"),
                          rs.getObject("max_total_ml", Integer.class),
                          rs.getString("note"),
                          rs.getString("source_url"),
                          rs.getObject("effective_date", LocalDate.class)));
            });
  }

  /**
   * 수량과 관계없이 세 위치가 모두 확실히 금지인지(log 12/23 조건 미충족, #266 저장 차단). 규칙이 금지하거나 입력한 조건이 기준을 벗어난 위치만 센다. 적용
   * 범위를 모르거나 사람이 봐야 하는 금지는 확실하지 않으므로 세지 않는다.
   */
  static boolean prohibited(RuleSet set, ConditionValues conditions) {
    return set != null
        && set.status() == Status.RULED
        && set.rules().size() == ItemLocation.values().length
        && set.rules().values().stream()
            .allMatch(
                r ->
                    (r.verdict() == CarriageResult.FORBIDDEN && !r.needsManualReview())
                        || r.conditions().stream()
                            .anyMatch(c -> c.appliesTo(conditions) && c.exceeded(conditions)));
  }

  static Map<ItemLocation, Verdict> judge(Long catalogId, RuleSet set, long totalQuantity) {
    return judge(catalogId, set, new Load(totalQuantity, 1, null, Map.of()));
  }

  static Map<ItemLocation, Verdict> judge(Long catalogId, RuleSet set, Load load) {
    long totalQuantity = load.totalQuantity();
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
        result.put(location, judge(set, applicable.get(location), prohibited, limit, load));
      }
    }
    return result;
  }

  private static Verdict judge(RuleSet set, Rule rule, boolean prohibited, Rule limit, Load load) {
    List<CarriageReason> reasons = new ArrayList<>();
    boolean forbidden = rule != null && rule.verdict() == CarriageResult.FORBIDDEN;
    if (forbidden) {
      reasons.add(
          rule.reason(
              prohibited ? CarriageReasonCode.PROHIBITED : CarriageReasonCode.INVALID_LOCATION));
    }
    List<Condition> conditions = rule == null ? List.of() : rule.conditions();
    List<Condition> applied =
        conditions.stream().filter(c -> c.appliesTo(load.conditions())).toList();
    applied.stream()
        .filter(c -> c.exceeded(load.conditions()))
        .forEach(c -> reasons.add(c.reason(CarriageReasonCode.CONDITION_NOT_MET)));
    if (limit != null) {
      reasons.add(
          new CarriageReason(
              CarriageReasonCode.QUANTITY_EXCEEDED,
              limit.note(),
              limit.sourceUrl(),
              limit.effectiveDate(),
              load.totalQuantity(),
              limit.maxQuantity()));
    }
    for (Condition c : applied) {
      Long own = c.ownMl(load.conditions(), load.quantity());
      if (own != null && load.otherMl().getOrDefault(c.totalKey(), 0L) + own > c.maxTotalMl()) {
        reasons.add(c.totalExceeded(load.otherMl().getOrDefault(c.totalKey(), 0L) + own));
      }
    }
    boolean forbiddenNow = !reasons.isEmpty();
    if (rule != null && rule.volumeDependent() && conditions.isEmpty()) {
      reasons.add(rule.reason(CarriageReasonCode.CONDITION_REQUIRED));
    }
    // 같은 정보를 두 번 묻지 않도록 하나만 남긴다. 무엇이 필요한지는 ConditionField로 준다
    conditions.stream()
        .filter(c -> c.missing(load.conditions()))
        .findFirst()
        .ifPresent(c -> reasons.add(c.reason(CarriageReasonCode.CONDITION_REQUIRED)));
    if (rule == null || set.status() != Status.RULED) {
      reasons.add(reviewReason(rule, CarriageReasonCode.UNREVIEWED));
    }
    if (rule != null && rule.needsManualReview()) {
      reasons.add(rule.reason(CarriageReasonCode.OUT_OF_SCOPE));
    } else if (limit != null && limit.needsManualReview()) {
      reasons.add(limit.reason(CarriageReasonCode.OUT_OF_SCOPE));
    }
    applied.stream()
        .filter(c -> c.needsApproval(load.conditions()))
        .forEach(c -> reasons.add(c.reason(CarriageReasonCode.OUT_OF_SCOPE)));
    if (set.overdue()) {
      reasons.add(reviewReason(rule, CarriageReasonCode.REVIEW_OVERDUE));
    }
    if (reasons.isEmpty()) {
      return new Verdict(
          rule.verdict(), rule.note(), rule.sourceUrl(), rule.effectiveDate(), List.of());
    }
    CarriageReason first = reasons.getFirst();
    CarriageResult result = forbiddenNow ? CarriageResult.FORBIDDEN : CarriageResult.NEEDS_REVIEW;
    return new Verdict(
        result, first.note(), first.sourceUrl(), first.effectiveDate(), List.copyOf(reasons));
  }

  private static CarriageReason reviewReason(Rule rule, CarriageReasonCode code) {
    return rule == null
        ? new CarriageReason(code, null, null, null, null, null)
        : rule.reason(code);
  }
}
