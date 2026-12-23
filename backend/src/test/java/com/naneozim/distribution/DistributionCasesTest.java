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

  @Test
  void C02_이미_맡은_삼각대를_포함한_무게에_수건만_더하면_기존_초과만_남는다() {
    Member sion = PROPOSAL.left();
    Member haram = new Member("하람", 15500, 15000);
    int towel = PROPOSAL.secondWeight();
    assertThat(excess(haram, haram.before())).isEqualTo(500);
    assertThat(excess(sion, sion.before() + towel) + excess(haram, haram.before())).isEqualTo(500);
    assertThat(excess(haram, haram.before() + towel)).isEqualTo(1300);
  }

  @Test
  void C06_초과가_없는_위치_조합은_시온_기내와_하람_위탁뿐이다() {
    record Slot(String name, int remaining) {}
    List<Slot> slots =
        List.of(
            new Slot("시온 기내", 1000),
            new Slot("시온 위탁", 500),
            new Slot("하람 기내", 200),
            new Slot("하람 위탁", 1500));
    List<List<String>> fits = new ArrayList<>();
    for (Slot boardGame : slots) {
      for (Slot mat : slots) {
        if (boardGame.remaining() >= 900
            && mat.remaining() >= 1200 + (boardGame == mat ? 900 : 0)) {
          fits.add(List.of(boardGame.name(), mat.name()));
        }
      }
    }
    assertThat(fits).containsExactly(List.of("시온 기내", "하람 위탁"));
  }

  @Test
  void C07_미확인_손소독제를_빼면_수건을_시온이_맡을_때_최소_여유가_더_크다() {
    int sion = 2000 + 1800;
    int haram = 2000 + 1000;
    int towel = PROPOSAL.secondWeight();
    assertThat(Math.min(sion - towel, haram)).isEqualTo(3000);
    assertThat(Math.min(sion, haram - towel)).isEqualTo(2200);
  }

  @Test
  void C08_C09_개인_보조배터리와_공용_한_개를_합쳐_두_개를_넘는_사람은_후보에서_빠진다() {
    assertThat(batteryCandidates(2, 0)).containsExactly("하람");
    assertThat(batteryCandidates(2, 2)).isEmpty();
  }

  private List<String> batteryCandidates(int sion, int haram) {
    record Owner(String name, int count) {}
    return List.of(new Owner("시온", sion), new Owner("하람", haram)).stream()
        .filter(owner -> owner.count() + 1 <= 2)
        .map(Owner::name)
        .toList();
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
