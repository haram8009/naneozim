import java.util.Arrays;
import java.util.List;

/** D03 계산 입력과 전수 계산의 기준 답안을 Java 21만으로 확인한다. */
final class ReferenceCheck {
  public static void main(String[] args) {
    for (var c : Cases.KNOWN) {
      check(c.id(), c.problem(), c.slots());
    }
    var first = Cases.KNOWN.getFirst();
    if (!first.problem().score(first.slots()).equals(new Problem.Score(0, -2200))) {
      throw new AssertionError("C01 기내 2kg씩을 합친 최소 여유는 2200g이다");
    }

    var a = new Problem.Member(true, 5000, 0, false, 0);
    var b = new Problem.Member(true, 1000, 0, false, 0);
    var battery = new Problem.Item(200, true, false, 0, 1, new int[] {1, 1});
    check("같은 품목 두 행", new Problem(List.of(a, b), List.of(battery, battery)), new int[] {0, 2});
    check("세 행은 합산 한도 초과", new Problem(List.of(a, b), List.of(battery, battery, battery)), null);
    var pair = new Problem.Item(400, true, false, 0, 2, new int[] {1, 1});
    check("두 개가 한 행이면 나눌 수 없다", new Problem(List.of(a, b), List.of(pair)), null);
    var any = new Problem.Item(300, true, true, 0, 1, null);
    var fly = new Problem.Member(true, 2000, 2000, true, 0);
    check("동점이면 첫 멤버 기내", new Problem(List.of(fly, fly), List.of(any)), new int[] {0});
    var ground = new Problem.Member(false, 0, 0, false, 0);
    check("혼합 이동", new Problem(List.of(fly, ground), List.of(any)), new int[] {2});
    checkSizeLimit();
    System.out.println("문서 " + Cases.KNOWN.size() + "건과 추가 배정 5건 일치, 전수 계산 크기 제한 확인");
  }

  private static void checkSizeLimit() {
    var large = Cases.random(new java.util.Random(1), 6, 20, Cases.Family.ROOMY);
    try {
      new Exhaustive().solve(large, 0);
      throw new AssertionError("성능 측정 입력은 전수 계산에서 제외한다");
    } catch (IllegalArgumentException expected) {
      // 조합이 너무 많은 입력은 탐색 전에 거절한다.
    }
  }

  private static void check(String id, Problem problem, int[] expected) {
    var result = new Exhaustive().solve(problem, Long.MAX_VALUE);
    var status = expected == null ? Engine.Status.INFEASIBLE : Engine.Status.OPTIMAL;
    if (result.status() != status || !Arrays.equals(result.slots(), expected)) {
      throw new AssertionError(id + " " + result.status() + " " + Arrays.toString(result.slots()));
    }
  }
}
