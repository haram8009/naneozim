package com.naneozim.carriage.application;

import com.naneozim.carriage.api.DistributionPreview;
import com.naneozim.carriage.api.DistributionPreview.*;
import com.naneozim.carriage.application.DistributionInputs.*;
import com.naneozim.carriage.application.DistributionSolver.*;
import com.naneozim.item.domain.ItemLocation;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.OffsetDateTime;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
public record DistributionPreviews(
    DistributionInputs inputs, PreviewStore store, MeterRegistry meters) {
  public DistributionPreview preview(long trip, long user, String session) {
    UUID request = UUID.randomUUID();
    long me = store.begin(trip, user, session, request);
    Snapshot input = inputs.read(trip, user);
    var sample = Timer.start(meters);
    Result result = DistributionSolver.solve(input);
    Status status = result.status();
    sample.stop(meters.timer("distribution.solve", "status", status.name()));
    UUID id = null;
    OffsetDateTime expires = null;
    if (status == Status.OPTIMAL) {
      id = UUID.randomUUID();
      expires = store.issue(trip, me, request, id, input, result);
      if (expires == null) {
        // 같은 세션의 새 계산이 이미 시작됐으면 참고용으로만 보낸다.
        id = null;
        status = Status.FEASIBLE;
      }
    }
    var excluded =
        input.rows().stream()
            .filter(r -> r.needsReview() || r.choices().isEmpty())
            .map(r -> new Excluded(r.id(), r.needsReview() ? "RULE_UNCONFIRMED" : "NO_CANDIDATE"))
            .toList();
    var assignments =
        result.assignments().stream()
            .map(a -> new Placement(a.itemId(), a.memberId(), a.location()))
            .toList();
    Map<Long, Long> weights = new HashMap<>();
    for (var row : input.rows()) weights.put(row.id(), row.weightG());
    List<Total> totals = new ArrayList<>();
    List<String> warnings = new ArrayList<>();
    long before = 0, after = 0;
    List<Person> people = assignments.isEmpty() ? List.of() : input.people();
    for (var p : people) {
      long cabin = 0, checked = 0;
      for (var a : assignments) {
        if (a.memberId() != p.id()) continue;
        if (a.location() == ItemLocation.CHECKED) checked += weights.get(a.itemId());
        else cabin += weights.get(a.itemId());
      }
      long base = p.allowance().noFlight() ? p.totalG() : p.cabinG() + p.checkedG();
      BagSummary bagBefore = summary(p, p.cabinG(), p.checkedG());
      BagSummary bagAfter = summary(p, p.cabinG() + cabin, p.checkedG() + checked);
      totals.add(new Total(p.id(), base, base + cabin + checked, bagBefore, bagAfter));
      if (bagBefore == null) continue;
      before += bagBefore.overG();
      long excess = bagAfter.overG();
      after += excess;
      if (p.id() == me && excess > 0) warnings.add("분배 후 내 수하물이 허용량을 " + excess + "g 초과해요.");
    }
    return new DistributionPreview(
        status.name(),
        id,
        expires,
        assignments,
        totals,
        assignments.isEmpty() ? null : new Over(before, after),
        blockers(input),
        excluded,
        warnings);
  }

  private static BagSummary summary(Person p, long cabin, long checked) {
    if (p.allowance().noFlight()) return null;
    return new BagSummary(
        Math.toIntExact(cabin),
        Math.toIntExact(checked),
        Math.toIntExact(Math.max(0, cabin - p.allowance().cabinAllowanceG())),
        Math.toIntExact(Math.max(0, checked - p.allowance().checkedAllowanceG())));
  }

  private static List<Map<String, Object>> blockers(Snapshot input) {
    List<Map<String, Object>> reasons = new ArrayList<>();
    if (!input.unconfirmed().isEmpty())
      reasons.add(Map.of("code", "NOT_ALL_CONFIRMED", "memberIds", input.unconfirmed()));
    if (!input.missing().isEmpty())
      reasons.add(Map.of("code", "WEIGHT_MISSING", "itemIds", input.missing()));
    if (input.nothingToAssign()) reasons.add(Map.of("code", "NOTHING_TO_ASSIGN"));
    return reasons;
  }
}
