package com.naneozim.carriage.application;

import com.naneozim.carriage.application.DistributionInputs.*;
import com.naneozim.item.domain.ItemLocation;
import java.util.*;

/** D07. 한 번의 계산에만 쓰는 탐색 상태다. D05가 짐 ID, 멤버 ID, 기내·위탁 순으로 준다. */
final class DistributionSolver {
  enum Status {
    BLOCKED,
    OPTIMAL,
    FEASIBLE,
    INFEASIBLE,
    TIMEOUT
  }

  record Assignment(long itemId, long memberId, ItemLocation location) {}

  record Result(Status status, List<Assignment> assignments) {}

  static Result solve(Snapshot input) {
    return solve(input, 3000);
  }

  static Result solve(Snapshot input, long millis) {
    long deadline = System.nanoTime() + millis * 1_000_000;
    var rows = input.rows().stream().filter(r -> !r.needsReview()).toList();
    if (!input.unconfirmed().isEmpty()
        || !input.missing().isEmpty()
        || input.nothingToAssign()
        || rows.isEmpty()) return new Result(Status.BLOCKED, List.of());
    var solver = new DistributionSolver(input.people(), rows, deadline);
    try {
      solver.optimize();
      solver.checkTime();
      return solver.result(solver.best == null ? Status.INFEASIBLE : Status.OPTIMAL);
    } catch (Expired e) {
      return solver.result(solver.best == null ? Status.TIMEOUT : Status.FEASIBLE);
    }
  }

  private final long deadline;
  private final List<Row> rows;
  private final boolean[] flying;
  private final boolean flights;
  // 항공편이 있는 사람은 위치별 남은 g, 없는 사람은 첫 칸에 전체 무게의 음수를 둔다.
  private final long[] left;
  private final Map<Long, Integer> index = new HashMap<>();
  private final Map<Limit, Long> used = new HashMap<>();
  private final int[] order;
  private final Choice[] picked;
  private Choice[] best;
  private long primary, secondary;
  private long nodes, minShortage = Long.MIN_VALUE;
  private final long unit;
  private int[][] fill;
  private int previous = -1;

  private DistributionSolver(List<Person> people, List<Row> rows, long deadline) {
    this.deadline = deadline;
    this.rows = rows;
    flying = new boolean[people.size()];
    left = new long[2 * people.size()];
    flights = people.stream().anyMatch(p -> !p.allowance().noFlight());
    for (int i = 0; i < people.size(); i++) {
      var p = people.get(i);
      index.put(p.id(), i);
      flying[i] = !p.allowance().noFlight();
      left[2 * i] = flying[i] ? p.allowance().cabinAllowanceG() - p.cabinG() : -p.totalG();
      left[2 * i + 1] = flying[i] ? p.allowance().checkedAllowanceG() - p.checkedG() : 0;
      if (flying[i]) minShortage = Math.max(minShortage, -left[2 * i] - left[2 * i + 1]);
    }
    // 두 목표값 모두 이 단위의 배수다. 음수인 여유도 같은 단위로 내림한다.
    long step = 0;
    if (flights) {
      for (long value : left) step = gcd(step, Math.abs(value));
    } else {
      for (var p : people) step = gcd(step, Math.abs(p.totalG() - people.getFirst().totalG()));
    }
    for (var r : rows) step = gcd(step, r.weightG());
    unit = Math.max(1, step);
    picked = new Choice[rows.size()];
    order =
        java.util.stream.IntStream.range(0, rows.size())
            .boxed()
            .sorted(
                Comparator.<Integer>comparingInt(i -> rows.get(i).choices().size())
                    .thenComparingLong(i -> -rows.get(i).weightG()))
            .mapToInt(i -> i)
            .toArray();
  }

  private static long gcd(long a, long b) {
    return b == 0 ? a : gcd(b, a % b);
  }

  private Result result(Status status) {
    if (best == null) return new Result(status, List.of());
    List<Assignment> assigned = new ArrayList<>();
    for (int i = 0; i < rows.size(); i++)
      assigned.add(new Assignment(rows.get(i).id(), best[i].memberId(), best[i].location()));
    return new Result(status, List.copyOf(assigned));
  }

  private void optimize() {
    if (rows.stream().anyMatch(r -> r.choices().isEmpty())) return;
    if (!find(0, Long.MAX_VALUE, Long.MAX_VALUE)) return;
    minimize(true, 0);
    if (flights) minimize(false, minShortage);
    // 최적값을 유지할 수 있는 가장 앞선 후보부터 고정한다.
    for (int i = 0; i < rows.size(); i++) {
      var row = rows.get(i);
      for (var c : row.choices()) {
        if (!fits(row, c)) continue;
        picked[i] = c;
        put(row, c, 1);
        if (best[i] == c || find(i + 1, primary, secondary)) break;
        put(row, c, -1);
      }
    }
  }

  // 가능한 상한은 찾을 때마다 실제 배정 점수로 좁힌다.
  private void minimize(boolean first, long low) {
    while (low < (first ? primary : secondary)) {
      long high = first ? primary : secondary;
      long mid = (low & high) + ((low ^ high) >> 1);
      mid -= Math.floorMod(mid, unit);
      boolean ok = first ? find(0, mid, Long.MAX_VALUE) : find(0, primary, mid);
      if (!ok) low = mid + unit;
    }
  }

  /** prefix 앞의 행은 이미 배정했다. 나머지는 후보가 적고 무거운 순서로 시도한다. */
  private boolean find(int prefix, long maxPrimary, long maxSecondary) {
    checkTime();
    int[] next = new int[order.length];
    long rest = 0;
    for (int i = prefix; i < rows.size(); i++) rest = Math.addExact(rest, rows.get(i).weightG());
    if (prefix != previous) {
      prepare(prefix, rest);
      previous = prefix;
    }
    int depth = 0;
    boolean found = false;
    while (depth >= 0) {
      if ((nodes++ & 511) == 0) checkTime();
      while (depth < order.length && order[depth] < prefix) depth++;
      if (depth == order.length || next[depth] == 0) {
        boolean possible = possible(rest, maxPrimary, maxSecondary, depth);
        if (depth == order.length && possible) {
          checkTime();
          best = picked.clone();
          found = true;
          break;
        }
        if (!possible && depth < order.length)
          next[depth] = rows.get(order[depth]).choices().size();
      }
      if (depth < order.length) {
        int i = order[depth];
        Row row = rows.get(i);
        if (next[depth] < row.choices().size()) {
          Choice c = row.choices().get(next[depth]++);
          if (!fits(row, c)) continue;
          picked[i] = c;
          put(row, c, 1);
          rest -= row.weightG();
          depth++;
          continue;
        }
        next[depth] = 0;
      }
      do {
        depth--;
      } while (depth >= 0 && order[depth] < prefix);
      if (depth >= 0) {
        int i = order[depth];
        put(rows.get(i), picked[i], -1);
        rest += rows.get(i).weightG();
      }
    }
    if (found) for (int i = prefix; i < rows.size(); i++) put(rows.get(i), picked[i], -1);
    return found;
  }

  // 남은 행의 부분합 중 각 상한 이하인 최대값. 표가 4MiB를 넘으면 느슨한 상한으로 탐색한다.
  private void prepare(int prefix, long rest) {
    fill = null;
    if (order.length > 256 || rest > 1_000_000L / order.length - 1) return;
    int size = (int) rest;
    fill = new int[order.length][size + 1];
    boolean[] sums = new boolean[size + 1];
    sums[0] = true;
    for (int d = order.length - 1; d >= 0; d--) {
      checkTime();
      if (order[d] < prefix) continue;
      int w = (int) rows.get(order[d]).weightG();
      for (int j = size; j >= w; j--) sums[j] |= sums[j - w];
      for (int j = 1; j <= size; j++) fill[d][j] = sums[j] ? j : fill[d][j - 1];
    }
  }

  private long fit(int d, long space, long rest) {
    if (space <= 0) return 0;
    if (space >= rest) return rest;
    return fill == null ? space : fill[d][(int) space];
  }

  // 남은 허용 초과로 다음 부분합에 닿지 못하면 그 자리의 빈틈을 쓸 수 없다.
  private long usable(int d, long space, long rest, long extra) {
    if (space <= 0) return 0;
    if (space >= rest) return rest;
    return rest - fit(d, rest - space, rest) - space > extra ? fit(d, space, rest) : space;
  }

  private boolean possible(long rest, long maxPrimary, long maxSecondary, int d) {
    long over = 0, worst = Long.MIN_VALUE, lightest = Long.MAX_VALUE;
    long total = rest;
    boolean unlimited = false;
    for (int i = 0; i < flying.length; i++) {
      if (flights && !flying[i]) {
        unlimited = true;
        continue;
      }
      long a = left[2 * i], b = left[2 * i + 1], load = Math.subtractExact(-a, b);
      worst = Math.max(worst, load);
      lightest = Math.min(lightest, load);
      if (flights) {
        if (load > maxSecondary) return false;
        over = Math.addExact(over, Math.addExact(Math.max(0, -a), Math.max(0, -b)));
      } else total = Math.addExact(total, load);
    }
    if (over > maxPrimary) return false;
    if (d == order.length) {
      if (!flights && worst - lightest > maxPrimary) return false;
      primary = flights ? over : worst - lightest;
      secondary = flights ? worst : 0;
      return true;
    }
    if (unlimited || maxPrimary == Long.MAX_VALUE) return true;
    long space = rest, capacity = rest, deficit = rest, extra = maxPrimary - over;
    for (int i = 0; i < flying.length; i++) {
      long a = left[2 * i], b = left[2 * i + 1];
      if (flights) {
        long cap = maxSecondary == Long.MAX_VALUE ? rest : fit(d, maxSecondary + a + b, rest);
        capacity -= Math.min(cap, capacity);
        long slots = usable(d, a, rest, extra) + usable(d, b, rest, extra);
        space -= Math.min(space, Math.min(slots, cap));
      } else {
        // 가장 무거운 사람이 x면 나머지는 모두 x - 한도 이상이어야 한다.
        long room = Math.floorDiv(total - maxPrimary, flying.length) + maxPrimary + a;
        long min = Math.max(worst, Math.ceilDiv(total, flying.length)) - maxPrimary + a;
        if (room < 0 || min > rest) return false;
        long maxAdd = fit(d, room, rest);
        long minAdd = min <= 0 ? 0 : rest - fit(d, rest - min, rest);
        if (maxAdd < minAdd || deficit < minAdd) return false;
        capacity -= Math.min(capacity, maxAdd);
        deficit -= minAdd;
      }
    }
    return capacity == 0 && (!flights || space <= extra);
  }

  private record Limit(long member, Object key) {}

  private boolean fits(Row row, Choice c) {
    if (c.remainingQuantity() != null
        && used.getOrDefault(new Limit(c.memberId(), row.catalogId()), 0L) + row.quantity()
            > c.remainingQuantity()) return false;
    for (var v : c.volumes())
      if (used.getOrDefault(new Limit(c.memberId(), v.key()), 0L) + v.ml() > v.remainingMl())
        return false;
    return true;
  }

  private void put(Row row, Choice c, int sign) {
    int slot = 2 * index.get(c.memberId()) + (c.location() == ItemLocation.CHECKED ? 1 : 0);
    left[slot] = Math.subtractExact(left[slot], sign * row.weightG());
    if (c.remainingQuantity() != null)
      used.merge(new Limit(c.memberId(), row.catalogId()), (long) sign * row.quantity(), Long::sum);
    for (var v : c.volumes())
      used.merge(new Limit(c.memberId(), v.key()), sign * v.ml(), Long::sum);
  }

  private static class Expired extends RuntimeException {}

  private void checkTime() {
    if (System.nanoTime() - deadline >= 0) throw new Expired();
  }
}
