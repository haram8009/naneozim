import java.util.Comparator;

/** 정답 대조용 전수 계산. 작은 입력만 시간 제한 없이 끝까지 확인한다. */
final class Exhaustive implements Engine {
  @Override
  public Result solve(Problem p, long limitMillis) {
    int n = p.items().size();
    if (n > 8 || p.members().size() > 3) {
      throw new IllegalArgumentException("전수 계산은 3명·8행까지만 지원합니다");
    }
    int[][] options = new int[n][];
    for (int i = 0; i < n; i++) options[i] = p.options(i);
    int[] picked = new int[n];
    int[][] best = new int[1][];
    Problem.Score[] bestScore = new Problem.Score[1];
    walk(p, options, 0, picked, best, bestScore);
    return new Result(best[0] == null ? Status.INFEASIBLE : Status.OPTIMAL, best[0]);
  }

  // 짐 번호 순서로 앞선 자리부터 보므로, 점수가 같으면 먼저 찾은 것이 순서에서 앞선다
  private void walk(
      Problem p, int[][] options, int i, int[] picked, int[][] best, Problem.Score[] bestScore) {
    if (i == picked.length) {
      if (!p.withinRoom(picked)) return;
      Problem.Score score = p.score(picked);
      if (bestScore[0] == null || ORDER.compare(score, bestScore[0]) < 0) {
        bestScore[0] = score;
        best[0] = picked.clone();
      }
      return;
    }
    for (int slot : options[i]) {
      picked[i] = slot;
      walk(p, options, i + 1, picked, best, bestScore);
    }
  }

  static final Comparator<Problem.Score> ORDER =
      Comparator.comparingInt(Problem.Score::primary).thenComparingInt(Problem.Score::secondary);
}
