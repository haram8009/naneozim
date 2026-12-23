package com.naneozim.carriage.application;

import com.naneozim.baggage.application.BaggageService;
import com.naneozim.baggage.domain.BaggageValues;
import com.naneozim.carriage.application.CarriageRules.Rule;
import com.naneozim.carriage.application.CarriageRules.RuleSet;
import com.naneozim.item.domain.ItemLocation;
import com.naneozim.item.domain.ItemRepository;
import com.naneozim.item.domain.SharedItem;
import com.naneozim.member.application.Membership;
import com.naneozim.trip.domain.Route;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** S20 분배 계산 전용. 개인별 한도와 후보는 응답에 내보내지 않는다. */
@Service
public class DistributionInputs {
  private final JdbcClient jdbc;
  private final Membership membership;
  private final BaggageService baggage;
  private final ItemRepository items;
  private final CarriageRules rules;
  private final CarriageCheck check;

  DistributionInputs(
      JdbcClient jdbc,
      Membership membership,
      BaggageService baggage,
      ItemRepository items,
      CarriageRules rules,
      CarriageCheck check) {
    this.jdbc = jdbc;
    this.membership = membership;
    this.baggage = baggage;
    this.items = items;
    this.rules = rules;
    this.check = check;
  }

  record Snapshot(
      Route route,
      List<Long> unconfirmed,
      List<Long> missing,
      boolean nothingToAssign,
      List<Person> people,
      List<Row> rows,
      String revisions,
      Map<Long, RuleSet> rules) {
    Snapshot(
        Route route,
        List<Long> unconfirmed,
        List<Long> missing,
        boolean nothingToAssign,
        List<Person> people,
        List<Row> rows) {
      this(route, unconfirmed, missing, nothingToAssign, people, rows, "", Map.of());
    }
  }

  record Person(long id, BaggageValues allowance, long cabinG, long checkedG, long totalG) {}

  record Row(
      long id,
      long version,
      Long catalogId,
      int quantity,
      long weightG,
      List<Choice> choices,
      boolean needsReview) {}

  /** 같은 멤버의 품목별 수량과 키별 용량은 여러 행이 공유한다. */
  record Choice(
      long memberId, ItemLocation location, Integer remainingQuantity, List<Volume> volumes) {}

  record Volume(String key, long ml, long remainingMl) {}

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Snapshot read(long tripId, long userId) {
    membership.requireMemberId(tripId, userId);
    Route route = check.route(tripId);
    var bags = baggage.findByTrip(tripId);
    boolean groundOnly = bags.values().stream().allMatch(BaggageValues::noFlight);
    List<Long> unconfirmed = new ArrayList<>();
    List<Person> people = new ArrayList<>();
    for (var t : totals(tripId)) {
      var bag = bags.get(t.id());
      if (!t.confirmed()
          || bag == null
          || (bag.noFlight() ? groundOnly && t.missing() : t.incomplete())) {
        unconfirmed.add(t.id());
        continue;
      }
      int weight = bag.bagWeightG();
      boolean cabin = !bag.noFlight() && bag.checkedAllowanceG() == 0;
      people.add(
          new Person(
              t.id(),
              bag,
              t.cabin() + (cabin ? weight : 0),
              t.checked() + (bag.noFlight() || cabin ? 0 : weight),
              t.total() + weight));
    }
    var shared = items.findSharedByTripId(tripId);
    var unknown = shared.stream().filter(i -> i.getValues().weightG() == null);
    var missing = unknown.map(SharedItem::getId).toList();
    var pending = shared.stream().filter(i -> i.getAssigneeMemberId() == null).toList();
    if (!unconfirmed.isEmpty() || !missing.isEmpty() || pending.isEmpty()) {
      return new Snapshot(
          route, List.copyOf(unconfirmed), missing, pending.isEmpty(), List.of(), List.of());
    }
    var ids = pending.stream().map(SharedItem::getCatalogItemId).filter(Objects::nonNull);
    var sets = rules.forCatalogItems(ids.distinct().toList(), route);
    var used = usage(tripId, route);
    var rows =
        pending.stream().map(i -> row(i, people, sets.get(i.getCatalogItemId()), used)).toList();
    return new Snapshot(
        route,
        List.of(),
        List.of(),
        false,
        List.copyOf(people),
        rows,
        revisions(tripId),
        new java.util.TreeMap<>(sets));
  }

  // 무게 합이 그대로인 체크·담당 변경과 재확정도 비교한다. 이름이나 개인 짐 내용은 읽지 않는다.
  private String revisions(long trip) {
    return jdbc.sql(
            """
      select jsonb_build_array(
        (select jsonb_agg(array[id,version] order by id) from item where trip_id=:trip),
        (select jsonb_agg(jsonb_build_array(member_id,item_id,updated_at) order by member_id,item_id)
           from required_item_state where trip_id=:trip),
        (select jsonb_agg(jsonb_build_array(id,confirmed_at) order by id)
           from member where trip_id=:trip and left_at is null))::text
      """)
        .param("trip", trip)
        .query(String.class)
        .single();
  }

  private Row row(SharedItem item, List<Person> people, RuleSet set, Usage used) {
    var v = item.getValues();
    Long id = item.getCatalogItemId();
    List<Choice> choices = new ArrayList<>();
    boolean review = false;
    Integer limit =
        set == null
            ? null
            : set.rules().values().stream()
                .map(Rule::maxQuantity)
                .filter(Objects::nonNull)
                .min(Integer::compareTo)
                .orElse(null);
    for (var p : people) {
      if (p.allowance().noFlight()) {
        choices.add(new Choice(p.id(), null, null, List.of()));
        continue;
      }
      long count = used.counts().getOrDefault(new Key(p.id(), id), 0L);
      var ml = used.ml().getOrDefault(p.id(), Map.of());
      var load = new CarriageRules.Load(count + v.quantity(), v.quantity(), v.conditions(), ml);
      var verdicts = CarriageRules.judge(id, set, load);
      for (var loc : List.of(ItemLocation.CABIN, ItemLocation.CHECKED)) {
        if (loc == ItemLocation.CHECKED && p.allowance().checkedAllowanceG() == 0) continue;
        var result = verdicts.get(loc).result();
        if (result == CarriageResult.NEEDS_REVIEW) review = true;
        if (result == CarriageResult.NEEDS_REVIEW || result == CarriageResult.FORBIDDEN) continue;
        Rule rule = set.rules().get(loc);
        List<Volume> volumes = new ArrayList<>();
        if (rule != null) {
          for (var c : rule.conditions()) {
            Long own = c.ownMl(v.conditions(), v.quantity());
            if (own != null)
              volumes.add(
                  new Volume(
                      c.totalKey(), own, c.maxTotalMl() - ml.getOrDefault(c.totalKey(), 0L)));
          }
        }
        choices.add(
            new Choice(
                p.id(), loc, limit == null ? null : limit - (int) count, List.copyOf(volumes)));
      }
    }
    return new Row(
        item.getId(),
        item.getVersion(),
        id,
        v.quantity(),
        (long) v.weightG() * v.quantity(),
        List.copyOf(choices),
        choices.isEmpty() && review);
  }

  // 필수 짐은 공통 행 대신 멤버별 값만 센다. 미정 공용 짐은 배정 전 합계에 들어가지 않는다.
  private static final String PACKED =
      """
      with packed as (
        select coalesce(owner_member_id,assignee_member_id) member_id,catalog_item_id,
               quantity,weight_g,location,conditions from item
        where trip_id=:trip and category in ('PERSONAL','SHARED')
          and coalesce(owner_member_id,assignee_member_id) is not null
        union all
        select s.member_id,i.catalog_item_id,s.quantity,s.weight_g,s.location,s.conditions
        from required_item_state s join item i on i.id=s.item_id where s.trip_id=:trip
      )
      """;

  private record Totals(
      long id,
      boolean confirmed,
      long cabin,
      long checked,
      long total,
      boolean missing,
      boolean incomplete) {}

  private List<Totals> totals(long trip) {
    return jdbc.sql(
            PACKED
                + """
      select m.id,m.confirmed_at is not null confirmed,
        coalesce(sum(weight_g::bigint*quantity) filter(where location='CABIN'),0) cabin,
        coalesce(sum(weight_g::bigint*quantity) filter(where location='CHECKED'),0) checked,
        coalesce(sum(weight_g::bigint*quantity),0) total,
        count(p.member_id) filter(where weight_g is null)>0 missing,
        count(p.member_id) filter(where location is null or (location<>'ON_BODY' and weight_g is null))>0 incomplete
      from member m left join packed p on p.member_id=m.id
      where m.trip_id=:trip and m.left_at is null group by m.id order by m.id
      """)
        .param("trip", trip)
        .query(Totals.class)
        .list();
  }

  private record Key(long member, Long catalog) {}

  private record Usage(Map<Key, Long> counts, Map<Long, Map<String, Long>> ml) {}

  private Usage usage(long trip, Route route) {
    Map<Key, Long> counts = new HashMap<>();
    Map<Long, Map<String, Long>> ml = new HashMap<>();
    // CarriageRules와 동일하게 노선별 규칙이 공통 규칙보다 앞선다.
    jdbc.sql(
            PACKED
                + """
      , effective as (
        select distinct on(catalog_item_id,location) id,catalog_item_id,location
        from carriage_rule where route=:route or route is null
        order by catalog_item_id,location,route nulls last
      )
      select p.member_id,p.catalog_item_id,null as total_key,sum(p.quantity)
      from packed p join member m on m.id=p.member_id and m.left_at is null
      where p.catalog_item_id in (select catalog_item_id from item where trip_id=:trip
        and category='SHARED' and assignee_member_id is null)
      group by p.member_id,p.catalog_item_id
      union all
      select p.member_id,null,c.total_key,sum((p.conditions->>'containerMl')::bigint*p.quantity)
      from packed p join member m on m.id=p.member_id and m.left_at is null
      join effective r using(catalog_item_id,location)
      join carriage_rule_condition c on c.carriage_rule_id=r.id
      where c.total_key is not null and (c.applies_to is null
        or (c.applies_to='AEROSOL' and p.conditions->>'aerosol'='true')
        or c.applies_to=p.conditions->>'toolType')
      group by p.member_id,c.total_key
      """)
        .param("trip", trip)
        .param("route", route.name())
        .query(
            rs -> {
              long member = rs.getLong(1);
              String key = rs.getString(3);
              if (key == null) counts.put(new Key(member, rs.getLong(2)), rs.getLong(4));
              else ml.computeIfAbsent(member, k -> new HashMap<>()).put(key, rs.getLong(4));
            });
    return new Usage(counts, ml);
  }
}
