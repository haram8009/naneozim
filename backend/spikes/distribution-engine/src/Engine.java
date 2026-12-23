interface Engine {
  enum Status {
    OPTIMAL,
    FEASIBLE,
    INFEASIBLE,
    TIMEOUT
  }

  /** slots는 짐마다 고른 자리. 해가 없으면 null이다. */
  record Result(Status status, int[] slots) {}

  Result solve(Problem p, long limitMillis);
}
