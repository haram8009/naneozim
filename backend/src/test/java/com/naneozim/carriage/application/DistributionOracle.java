package com.naneozim.carriage.application;

import static com.naneozim.carriage.application.DistributionSolver.Status.*;

import com.naneozim.carriage.application.DistributionInputs.*;
import com.naneozim.carriage.application.DistributionSolver.*;
import com.naneozim.item.domain.ItemLocation;
import java.util.ArrayList;
import java.util.List;

/** D09 정답표. 후보의 곱집합을 모두 방문하고 완성된 배정만 처음부터 다시 채점한다. */
final class DistributionOracle {
  private final Snapshot input;
  private final Choice[] selected;
  private long minimum = Long.MAX_VALUE;
  private long margin = Long.MIN_VALUE;
  private Result best = new Result(INFEASIBLE, List.of());

  static Result solve(Snapshot input) {
    if (input.people().size() > 3 || input.rows().size() > 8) throw new IllegalArgumentException();
    var rows = new ArrayList<Row>();
    for (var row : input.rows()) if (!row.needsReview()) rows.add(row);
    if (input.nothingToAssign()
        || rows.isEmpty()
        || !input.unconfirmed().isEmpty()
        || !input.missing().isEmpty()) return new Result(BLOCKED, List.of());
    var oracle =
        new DistributionOracle(
            new Snapshot(input.route(), List.of(), List.of(), false, input.people(), rows));
    oracle.visit(0);
    return oracle.best;
  }

  private DistributionOracle(Snapshot input) {
    this.input = input;
    selected = new Choice[input.rows().size()];
  }

  private void visit(int depth) {
    if (depth == selected.length) {
      if (withinLimits()) score();
      return;
    }
    // D05가 넘긴 짐 ID, 멤버 ID, 기내·위탁 순서로 열거한다. 동점이면 첫 답을 유지한다.
    for (var choice : input.rows().get(depth).choices()) {
      selected[depth] = choice;
      visit(depth + 1);
    }
  }

  private boolean withinLimits() {
    var rows = input.rows();
    for (int i = 0; i < selected.length; i++) {
      var c = selected[i];
      if (c.remainingQuantity() != null) {
        long quantity = 0;
        for (int j = 0; j < selected.length; j++) {
          if (c.memberId() == selected[j].memberId()
              && rows.get(i).catalogId().equals(rows.get(j).catalogId()))
            quantity += rows.get(j).quantity();
        }
        if (quantity > c.remainingQuantity()) return false;
      }
      for (var limit : c.volumes()) {
        long sum = 0;
        for (var other : selected) {
          if (other.memberId() != c.memberId()) continue;
          for (var v : other.volumes()) if (limit.key().equals(v.key())) sum += v.ml();
        }
        if (sum > limit.remainingMl()) return false;
      }
    }
    return true;
  }

  private void score() {
    long excess = 0, least = Long.MAX_VALUE, light = Long.MAX_VALUE, heavy = 0;
    for (var p : input.people()) {
      long cabin = p.cabinG(), checked = p.checkedG(), total = p.totalG();
      for (int i = 0; i < selected.length; i++) {
        if (selected[i].memberId() != p.id()) continue;
        long grams = input.rows().get(i).weightG();
        total += grams;
        if (selected[i].location() == ItemLocation.CABIN) cabin += grams;
        if (selected[i].location() == ItemLocation.CHECKED) checked += grams;
      }
      if (p.allowance().noFlight()) {
        light = Math.min(light, total);
        heavy = Math.max(heavy, total);
      } else {
        long a = p.allowance().cabinAllowanceG() - cabin;
        long b = p.allowance().checkedAllowanceG() - checked;
        excess += Math.max(0, -a) + Math.max(0, -b);
        least = Math.min(least, a + b);
      }
    }
    long cost = least == Long.MAX_VALUE ? heavy - light : excess;
    if (cost > minimum || cost == minimum && least <= margin) return;
    minimum = cost;
    margin = least;
    List<Assignment> answer = new ArrayList<>();
    for (int i = 0; i < selected.length; i++) {
      var c = selected[i];
      answer.add(new Assignment(input.rows().get(i).id(), c.memberId(), c.location()));
    }
    best = new Result(OPTIMAL, List.copyOf(answer));
  }
}
