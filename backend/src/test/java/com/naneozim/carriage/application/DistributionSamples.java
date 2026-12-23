package com.naneozim.carriage.application;

import static com.naneozim.item.domain.ItemLocation.*;

import com.naneozim.baggage.domain.BaggageValues;
import com.naneozim.carriage.application.DistributionInputs.*;
import com.naneozim.carriage.application.DistributionSolver.Result;
import com.naneozim.trip.domain.Route;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

final class DistributionSamples {
  static Snapshot small(int seed) {
    Random r = new Random(270_000L + seed);
    int members = 1 + seed % 3, count = 1 + seed % 8;
    List<Person> people = new ArrayList<>();
    List<Row> rows = new ArrayList<>();
    for (int i = 0; i < members; i++) {
      boolean ground = seed % 5 == 0 || (seed % 5 == 1 && i == 1);
      var bag =
          ground
              ? BaggageValues.noFlight(0)
              : BaggageValues.flight(1500, r.nextBoolean() ? 2000 : 0, 0);
      long a = r.nextInt(2001), b = ground || bag.checkedAllowanceG() > 0 ? r.nextInt(2501) : 0;
      people.add(new Person(10 + i, bag, a, b, a + b));
    }
    for (int i = 0; i < count; i++) {
      int qty = 1 + r.nextInt(2);
      long type = r.nextInt(4);
      List<Choice> choices = new ArrayList<>();
      for (var p : people) {
        if (p.allowance().noFlight()) {
          choices.add(new Choice(p.id(), null, null, List.of()));
          continue;
        }
        Integer left = type == 0 ? 2 : null;
        var volumes =
            type == 1 || type == 2
                ? List.of(new Volume("AEROSOL", qty * 60, 180))
                : List.<Volume>of();
        int mask = seed % 2 == 0 ? 1 + r.nextInt(3) : r.nextInt(4);
        if ((mask & 1) != 0) choices.add(new Choice(p.id(), CABIN, left, volumes));
        if ((mask & 2) != 0 && p.allowance().checkedAllowanceG() > 0)
          choices.add(new Choice(p.id(), CHECKED, left, volumes));
      }
      long grams =
          (seed % 17 == 0
                  ? 2_000_000_000L
                  : (seed % 7 == 0 ? r.nextInt(1500) : 50L * r.nextInt(30)))
              * qty;
      rows.add(new Row(100 + i, 0, type, qty, grams, choices, false));
    }
    return new Snapshot(Route.INTERNATIONAL, List.of(), List.of(), false, people, rows);
  }

  // 기내 1kg 여섯 묶음과 위탁 2kg 여섯 묶음을 섞는다. 행마다 위치 선택이 가능한 경우도 포함한다.
  static Snapshot representative() {
    int[] grams = {
      1500, 900, 1200, 500, 1000, 700, 1700, 800, 100, 1000, 300, 1400, 300, 1100, 600, 1000, 1300,
      900, 700, 1000
    };
    List<Person> people = new ArrayList<>();
    List<Row> rows = new ArrayList<>();
    for (int i = 1; i <= 6; i++) {
      var bag = BaggageValues.flight(7000, 15000, 0);
      people.add(new Person(i, bag, 6000, 13000, 19000));
    }
    for (int i = 0; i < grams.length; i++) {
      List<Choice> choices = new ArrayList<>();
      for (var p : people) {
        if (grams[i] <= 1000) choices.add(new Choice(p.id(), CABIN, null, List.of()));
        if (i != 1 && i != 8) choices.add(new Choice(p.id(), CHECKED, null, List.of()));
      }
      rows.add(new Row(101 + i, 0, null, 1, grams[i], choices, false));
    }
    return new Snapshot(Route.INTERNATIONAL, List.of(), List.of(), false, people, rows);
  }

  static Result timed(Snapshot input) {
    long start = System.nanoTime();
    var result = DistributionSolver.solve(input);
    long elapsed = System.nanoTime() - start;
    System.out.printf(
        "%s %s %.3f ms%n", System.getProperty("os.arch"), result.status(), elapsed / 1e6);
    if (elapsed > 3_000_000_000L) throw new AssertionError("3초 초과");
    return result;
  }

  /** Gradle testClasses 결과를 배포 JRE에서도 그대로 실행한다. */
  public static void main(String[] args) {
    var input = representative();
    var first = timed(input);
    verify(input, first);
    for (int i = 0; i < 4; i++) {
      if (!first.equals(timed(input))) throw new AssertionError("배정 변경");
    }
    System.out.println(first.assignments());
  }

  static void verify(Snapshot input, Result result) {
    if (result.status() != DistributionSolver.Status.OPTIMAL || result.assignments().size() != 20)
      throw new AssertionError(result);
    long[] cabin = new long[6], checked = new long[6];
    for (int i = 0; i < 20; i++) {
      var row = input.rows().get(i);
      var a = result.assignments().get(i);
      if (a.itemId() != row.id()
          || !row.choices().contains(new Choice(a.memberId(), a.location(), null, List.of())))
        throw new AssertionError(a);
      var loads = a.location() == CABIN ? cabin : checked;
      loads[(int) a.memberId() - 1] += row.weightG();
    }
    // 총 여유와 짐이 모두 18kg이므로 각 칸이 꽉 차면 초과 합과 최소 여유가 모두 0으로 최적이다.
    for (int i = 0; i < 6; i++)
      if (cabin[i] != 1000 || checked[i] != 2000) throw new AssertionError("무게 불일치");
  }
}
