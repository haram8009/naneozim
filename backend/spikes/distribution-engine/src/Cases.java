import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** 문서의 사례(docs/plan/ai-distribution-scenarios.md)와 무작위 입력. 씨앗이 같으면 같은 입력이다. */
final class Cases {
  record Known(String id, Problem problem, int[] slots) {}

  /** 6명·20개 묶음. 무게 단위가 작을수록 딱 맞는 조합을 찾고 증명하기 어렵다. */
  enum Family {
    ROOMY("여유 있음, 50g 단위"),
    TIGHT("남은 자리 거의 없음, 50g 단위"),
    OVER("전체가 한도 초과, 50g 단위"),
    GRAMS("여유 있음, 1g 단위"),
    TIGHT_GRAMS("남은 자리 거의 없음, 1g 단위"),
    SAME("같은 무게 20개"),
    RULES("기내·위탁 전용과 수량 한도"),
    MIXED("두 명은 항공편 없음"),
    GROUND("모두 항공편 없음, 50g 단위"),
    GROUND_GRAMS("모두 항공편 없음, 1g 단위");

    final String title;

    Family(String title) {
      this.title = title;
    }
  }

  static final List<Known> KNOWN =
      List.of(
          new Known("C01", pair(fly(2000, 1800), fly(2000, 1000), checked(1500), checked(800)), at(1, 3)),
          new Known("C02", pair(fly(2000, 1800), fly(2000, -500), checked(800)), at(1)),
          new Known("C06", pair(fly(1000, 500), fly(200, 1500), any(900), any(1200)), at(0, 3)),
          new Known("C07", pair(fly(2000, 1800), fly(2000, 1000), checked(800)), at(1)),
          new Known(
              "C08",
              pair(
                  fly(3000, 3000),
                  fly(2000, 2000),
                  new Problem.Item(200, true, false, 0, 1, new int[] {0, 2})),
              at(2)),
          new Known(
              "C09",
              pair(
                  fly(3000, 3000),
                  fly(2000, 2000),
                  new Problem.Item(200, true, false, 0, 1, new int[] {0, 0})),
              null),
          new Known("C10", pair(ground(8000), ground(9000), any(1500), any(800)), at(0, 2)));

  static Problem random(Random r, int members, int items, Family f) {
    int unit = f.name().endsWith("GRAMS") ? 1 : 50;
    int[] weights = new int[items];
    for (int i = 0; i < items; i++) {
      weights[i] = f == Family.SAME ? 700 : between(r, 100, 2500, unit);
    }
    int total = Arrays.stream(weights).sum();
    double room =
        switch (f) {
          case TIGHT, TIGHT_GRAMS -> 1.02;
          case OVER -> 0.8;
          default -> 1.6;
        };
    boolean grounded = f == Family.GROUND || f == Family.GROUND_GRAMS;
    List<Problem.Member> people = new ArrayList<>();
    for (int m = 0; m < members; m++) {
      if (grounded || (f == Family.MIXED && m >= members - members / 3)) {
        people.add(ground(between(r, 5000, 12000, unit)));
        continue;
      }
      int left = (int) (total * room / members * (0.7 + 0.6 * r.nextDouble()));
      int cabin = (int) (left * (0.2 + 0.2 * r.nextDouble())) / unit * unit;
      int checked = (left - cabin) / unit * unit;
      // 이미 초과한 자리와 위탁 한도 0도 섞는다
      if (r.nextInt(12) == 0) cabin = -between(r, 50, 500, unit);
      boolean noChecked = r.nextInt(12) == 0;
      people.add(new Problem.Member(true, cabin, noChecked ? 0 : checked, !noChecked, 0));
    }
    int[][] kinds = new int[2][members];
    for (int[] k : kinds) for (int m = 0; m < members; m++) k[m] = r.nextInt(4);
    List<Problem.Item> list = new ArrayList<>();
    for (int i = 0; i < items; i++) {
      int rule = f == Family.RULES ? r.nextInt(6) : 5;
      list.add(
          rule < 2
              ? new Problem.Item(weights[i], true, false, rule, 1 + r.nextInt(2), kinds[rule])
              : new Problem.Item(weights[i], rule != 2, rule != 3, i + 2, 1, null));
    }
    return new Problem(people, list);
  }

  private static int between(Random r, int low, int high, int unit) {
    return (low + r.nextInt(high - low + 1)) / unit * unit;
  }

  private static Problem pair(Problem.Member a, Problem.Member b, Problem.Item... items) {
    return new Problem(List.of(a, b), List.of(items));
  }

  private static Problem.Member fly(int cabinLeft, int checkedLeft) {
    return new Problem.Member(true, cabinLeft, checkedLeft, true, 0);
  }

  private static Problem.Member ground(int total) {
    return new Problem.Member(false, 0, 0, false, total);
  }

  private static Problem.Item any(int weight) {
    return new Problem.Item(weight, true, true, 0, 1, null);
  }

  private static Problem.Item checked(int weight) {
    return new Problem.Item(weight, false, true, 0, 1, null);
  }

  private static int[] at(int... slots) {
    return slots;
  }
}
