package com.naneozim.distribution;

import static com.naneozim.distribution.DistributionCases.*;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class DistributionCasesTest {
  @Test
  void 시온과_하람의_위탁_네_조합이_기획서와_일치한다() {
    assertThat(combinations(PROPOSAL))
        .containsExactlyInAnyOrder(
            new Result("시온", "하람", 14700, 14800, 0),
            new Result("하람", "시온", 14000, 15500, 500),
            new Result("시온", "시온", 15500, 14000, 500),
            new Result("하람", "하람", 13200, 16300, 1300));
  }

  static List<Scenario> scenarios() {
    return ALL;
  }

  @ParameterizedTest
  @MethodSource("scenarios")
  void 기준_답안은_후보를_역순으로_확인해도_유일하다(Scenario scenario) {
    List<Result> results = combinations(scenario);
    assertThat(best(scenario, results)).containsExactly(scenario.expected());
    assertThat(best(scenario, results.reversed())).containsExactly(scenario.expected());
  }

  // 두 사람과 나눌 수 없는 두 짐만 전수 대조한다. 운영 엔진과 계산 코드를 공유하지 않는다.
  private List<Result> combinations(Scenario scenario) {
    Member left = scenario.left();
    Member right = scenario.right();
    List<Member> members = List.of(left, right);
    List<Result> results = new ArrayList<>();
    for (Member first : members) {
      for (Member second : members) {
        int leftAfter =
            left.before()
                + (first == left ? scenario.firstWeight() : 0)
                + (second == left ? scenario.secondWeight() : 0);
        int rightAfter =
            right.before()
                + (first == right ? scenario.firstWeight() : 0)
                + (second == right ? scenario.secondWeight() : 0);
        results.add(
            new Result(
                first.name(),
                second.name(),
                leftAfter,
                rightAfter,
                excess(left, leftAfter) + excess(right, rightAfter)));
      }
    }
    return results;
  }

  private int excess(Member member, int after) {
    return member.limit() == null ? 0 : Math.max(0, after - member.limit());
  }

  private List<Result> best(Scenario scenario, List<Result> results) {
    Integer left = scenario.left().limit();
    Integer right = scenario.right().limit();
    Comparator<Result> order;
    if (left == null && right == null) {
      order = Comparator.comparingInt(r -> Math.abs(r.leftAfter() - r.rightAfter()));
    } else {
      order =
          Comparator.comparingInt(Result::excess)
              .thenComparingInt(
                  r ->
                      Math.max(
                          left == null ? Integer.MIN_VALUE : r.leftAfter() - left,
                          right == null ? Integer.MIN_VALUE : r.rightAfter() - right));
    }
    Result best = results.stream().min(order).orElseThrow();
    return results.stream().filter(r -> order.compare(r, best) == 0).toList();
  }
}
