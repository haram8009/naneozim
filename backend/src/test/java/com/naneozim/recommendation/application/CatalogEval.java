package com.naneozim.recommendation.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * 이름 매칭 후보 평가(AI·N 작업표 N04)의 채점과 출력. 채점 기준은 docs/plan/ai-catalog-eval.md '채점' 절이다. 건별 결과 JSON이
 * 원본이고, 문서의 '결과' 절은 그 JSON에서 만든다.
 */
final class CatalogEval {

  /** 평가셋 한 건(backend/src/test/resources/eval/catalog-suggestions.json). answers가 비면 정답 없는 이름이다. */
  record Case(
      String id,
      String input,
      List<String> answers,
      String kind,
      boolean keepsDetail,
      String note) {

    boolean hasAnswer() {
      return !answers.isEmpty();
    }
  }

  /**
   * 한 건의 응답과 그 호출의 토큰·지연. 모델을 부르지 않았으면 토큰과 지연은 0이다.
   *
   * @param candidates 후보 표준명, 응답 순서대로
   * @param caution 반입 검사에 쓴 주의 품목의 표준명. 없으면 null. 채점에는 넣지 않는다
   * @param latencyMs 모델 호출 한 번에 걸린 시간
   */
  record Outcome(
      String id,
      CatalogSuggestionStatus status,
      List<String> candidates,
      String caution,
      boolean keepsDetail,
      int inputTokens,
      int outputTokens,
      long latencyMs) {

    /** 시간 제한에 걸린 호출은 토큰이 0이어도 부른 것이다. */
    boolean called() {
      return latencyMs > 0;
    }
  }

  /** 한 번 돌린 결과. catalogSize는 보낸 품목 수다. */
  record Report(
      String model, LocalDate ranOn, int catalogSize, int promptVersion, List<Outcome> outcomes) {}

  /**
   * 모든 회차를 합친 점수. 정답 있는 이름 answered/answeredTotal, 정답 없는 이름 empty/emptyTotal.
   *
   * @param weak 부른 횟수의 {@link #MIN_CASE_PERCENT}%를 맞히지 못한 이름의 ID
   */
  record Score(int answered, int answeredTotal, int empty, int emptyTotal, List<String> weak) {

    boolean passes() {
      return atLeast(answered, answeredTotal, MIN_PERCENT)
          && atLeast(empty, emptyTotal, MIN_PERCENT)
          && weak.isEmpty();
    }
  }

  private static boolean atLeast(int right, int total, int percent) {
    return right * 100 >= total * percent;
  }

  /** 공식 표준 단가(ai-packing.md 6장), 100만 토큰당 달러. */
  private record Price(BigDecimal input, BigDecimal output) {}

  private static final Map<String, Price> PRICES =
      Map.of(
          "nano", new Price(new BigDecimal("0.20"), new BigDecimal("1.25")),
          "mini", new Price(new BigDecimal("0.75"), new BigDecimal("4.50")));

  private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

  private static final JsonMapper JSON = JsonMapper.builder().build();

  /** 같은 입력도 실행마다 답이 바뀌어 이름마다 부르는 횟수(log 12/23, #328). */
  static final int RUNS = 10;

  /** 정답 있는 이름과 정답 없는 이름이 각각 맞아야 하는 비율. */
  static final int MIN_PERCENT = 95;

  /** 이름 하나하나가 맞아야 하는 비율. 매번 틀리는 이름이 전체 비율에 묻히지 않게 한다. */
  static final int MIN_CASE_PERCENT = 80;

  private CatalogEval() {}

  static List<Case> readCases(String json) {
    return JSON.readValue(json, new TypeReference<List<Case>>() {});
  }

  /** OFF·FAILED·MATCHED는 맞지 않다. keepsDetail도 같아야 한다. */
  static boolean correct(Case c, Outcome o) {
    if (o.keepsDetail() != c.keepsDetail()) {
      return false;
    }
    if (c.hasAnswer()) {
      return o.status() == CatalogSuggestionStatus.READY
          && o.candidates().stream()
              .limit(CatalogPrompt.MAX_CANDIDATES)
              .anyMatch(c.answers()::contains);
    }
    return o.status() == CatalogSuggestionStatus.NONE && o.candidates().isEmpty();
  }

  /** 응답이 없는 건은 틀린 것으로 센다. */
  static Score score(List<Case> cases, List<Report> runs) {
    List<Map<String, Outcome>> byRun = runs.stream().map(r -> byId(r.outcomes())).toList();
    int answered = 0;
    int answeredTotal = 0;
    int empty = 0;
    int emptyTotal = 0;
    List<String> weak = new ArrayList<>();
    for (Case c : cases) {
      int right = right(c, byRun);
      if (c.hasAnswer()) {
        answeredTotal += runs.size();
        answered += right;
      } else {
        emptyTotal += runs.size();
        empty += right;
      }
      if (!atLeast(right, runs.size(), MIN_CASE_PERCENT)) {
        weak.add(c.id());
      }
    }
    return new Score(answered, answeredTotal, empty, emptyTotal, List.copyOf(weak));
  }

  private static int right(Case c, List<Map<String, Outcome>> byRun) {
    return (int)
        byRun.stream().map(m -> m.get(c.id())).filter(o -> o != null && correct(c, o)).count();
  }

  /** 회차마다 머리 줄 하나 뒤에 한 줄에 한 건. 다시 돌렸을 때 바뀐 건만 diff에 보인다. */
  static String json(List<Report> runs) {
    return runs.stream().map(CatalogEval::json).collect(Collectors.joining(",\n", "[\n", "\n]\n"));
  }

  private static String json(Report report) {
    String head =
        "{\"model\":%s,\"ranOn\":\"%s\",\"catalogSize\":%d,\"promptVersion\":%d,\"outcomes\":["
            .formatted(
                JSON.writeValueAsString(report.model()),
                report.ranOn(),
                report.catalogSize(),
                report.promptVersion());
    return report.outcomes().stream()
        .map(JSON::writeValueAsString)
        .collect(Collectors.joining(",\n", head + "\n", "\n]}"));
  }

  static List<Report> readRuns(String json) {
    return JSON.readValue(json, new TypeReference<List<Report>>() {});
  }

  /** {@link #RUNS}번을 다 돌렸고, 모델을 부르지 않은 건이 없고, 합친 점수가 기준을 넘었다. */
  static boolean passes(List<Case> cases, List<Report> runs) {
    return runs.size() == RUNS && notEvaluated(runs) == 0 && score(cases, runs).passes();
  }

  /** OFF·MATCHED인 건수. 모델이 답한 것이 아니라 원인을 고치고 다시 평가한다(문서 '채점' 절). */
  private static long notEvaluated(List<Report> runs) {
    return count(runs, CatalogSuggestionStatus.OFF) + count(runs, CatalogSuggestionStatus.MATCHED);
  }

  private static long count(List<Report> runs, CatalogSuggestionStatus status) {
    return runs.stream()
        .flatMap(r -> r.outcomes().stream())
        .filter(o -> o.status() == status)
        .count();
  }

  private static String verdict(List<Case> cases, List<Report> runs) {
    long notEvaluated = notEvaluated(runs);
    if (notEvaluated > 0) {
      return "다시 평가 필요 (OFF·MATCHED %d건)".formatted(notEvaluated);
    }
    return passes(cases, runs) ? "통과" : "기준 미달";
  }

  private static String rate(int right, int total) {
    return "%d / %d (%.1f%%)".formatted(right, total, total == 0 ? 0 : right * 100.0 / total);
  }

  static String resultSection(List<Case> cases, List<Report> runs) {
    Report first = runs.getFirst();
    Score score = score(cases, runs);
    List<Outcome> called =
        runs.stream().flatMap(r -> r.outcomes().stream()).filter(Outcome::called).toList();
    List<Outcome> answered = called.stream().filter(o -> o.inputTokens() > 0).toList();
    double avgIn = answered.stream().mapToInt(Outcome::inputTokens).average().orElse(0);
    double avgOut = answered.stream().mapToInt(Outcome::outputTokens).average().orElse(0);
    StringBuilder md = new StringBuilder("## 결과\n\n");
    md.append(
        "`CatalogEvalRun`이 짐 추가·수정 화면과 같은 경로(`ItemAnalyses` → `ItemEstimates` → `ModelCaller`)로 돌려 만들었다."
            + " 건별 원본은 [catalog-results.json](../../backend/eval/catalog-results.json)이고, 이 절은 그 JSON에서 만든다."
            + " 돌리는 법은 [backend/eval/README.md](../../backend/eval/README.md).\n\n");
    md.append("| 항목 | 값 |\n|---|---|\n");
    md.append(row("모델", first.model()));
    md.append(row("돌린 날", first.ranOn().toString()));
    md.append(row("보낸 품목 수", String.valueOf(first.catalogSize())));
    md.append(row("지시문 버전", String.valueOf(first.promptVersion())));
    md.append(row("이름마다 부른 횟수", "%d번 (기준 %d번)".formatted(runs.size(), RUNS)));
    md.append(row("정답 있는 이름", rate(score.answered(), score.answeredTotal())));
    md.append(row("정답 없는 이름", rate(score.empty(), score.emptyTotal())));
    md.append(
        row(
            MIN_CASE_PERCENT + "%를 못 맞힌 이름",
            score.weak().isEmpty() ? "없음" : String.join(", ", score.weak())));
    md.append(row("응답 실패(FAILED)", count(runs, CatalogSuggestionStatus.FAILED) + "번"));
    md.append(row("판정", verdict(cases, runs)));
    md.append(row("모델 호출", called.size() + "번"));
    md.append(
        row("요청 토큰(응답 온 호출 평균)", "입력 %d, 출력 %d".formatted(Math.round(avgIn), Math.round(avgOut))));
    md.append(
        row(
            "지연(평균 / 최대)",
            "%dms / %dms"
                .formatted(
                    Math.round(called.stream().mapToLong(Outcome::latencyMs).average().orElse(0)),
                    called.stream().mapToLong(Outcome::latencyMs).max().orElse(0))));
    md.append(row("1회 비용", cost(first.model(), answered)));
    md.append(
        "\n답 칸은 같은 답을 묶어 많이 나온 순서로 적고 괄호에 횟수를 적는다. 후보가 없으면 -, 틀린 답은 앞에 ✗를 붙인다. 주의 품목은 반입 검사에 쓴 품목이고 채점에는 넣지 않는다.\n");
    md.append("\n| ID | 입력 | 답(횟수) | 맞은 횟수 | 주의 품목(횟수) |\n|---|---|---|---:|---|\n");
    List<Map<String, Outcome>> byRun = runs.stream().map(r -> byId(r.outcomes())).toList();
    for (Case c : cases) {
      String cells = counted(byRun, c, o -> (o != null && correct(c, o) ? "" : "✗ ") + cell(o));
      String cautions =
          counted(byRun, c, o -> o == null || o.caution() == null ? "-" : o.caution());
      md.append(
          "| %s | %s | %s | %d / %d | %s |\n"
              .formatted(c.id(), c.input(), cells, right(c, byRun), runs.size(), cautions));
    }
    return md.toString();
  }

  /** 같은 답을 묶어 많이 나온 순서로 적는다. */
  private static String counted(
      List<Map<String, Outcome>> byRun, Case c, Function<Outcome, String> text) {
    Map<String, Long> counts =
        byRun.stream()
            .map(m -> m.get(c.id()))
            .collect(Collectors.groupingBy(text, TreeMap::new, Collectors.counting()));
    return counts.entrySet().stream()
        .sorted(
            Map.Entry.<String, Long>comparingByValue()
                .reversed()
                .thenComparing(e -> e.getKey().startsWith("✗")))
        .map(e -> e.getKey() + " (" + e.getValue() + ")")
        .collect(Collectors.joining("<br>"));
  }

  private static String cell(Outcome o) {
    if (o == null) {
      return "돌리지 않음";
    }
    return switch (o.status()) {
      case READY, NONE -> o.candidates().isEmpty() ? "-" : String.join(", ", o.candidates());
      default -> o.status().name();
    };
  }

  /** 문서의 '## 결과' 절부터 끝까지를 바꾼다. 결과 절은 문서의 마지막 절이다. 없으면 끝에 붙인다. */
  static String replaceSection(String doc, String section) {
    int at = doc.indexOf("\n## 결과\n");
    String head = at < 0 ? doc : doc.substring(0, at + 1);
    return (head.endsWith("\n\n") ? head : head + "\n") + section;
  }

  /** 응답이 온 호출의 평균 토큰으로 계산한다. 단가표에 없는 모델이면 적지 않는다. */
  private static String cost(String model, List<Outcome> called) {
    Optional<Price> price =
        PRICES.entrySet().stream()
            .filter(e -> model != null && model.contains(e.getKey()))
            .map(Map.Entry::getValue)
            .findFirst();
    if (price.isEmpty() || called.isEmpty()) {
      return "단가표에 없는 모델이거나 호출이 없다";
    }
    BigDecimal input = BigDecimal.valueOf(called.stream().mapToLong(Outcome::inputTokens).sum());
    BigDecimal output = BigDecimal.valueOf(called.stream().mapToLong(Outcome::outputTokens).sum());
    BigDecimal perCall =
        input
            .multiply(price.get().input())
            .add(output.multiply(price.get().output()))
            .divide(MILLION.multiply(BigDecimal.valueOf(called.size())), 12, RoundingMode.HALF_UP);
    return "$%s (1만 회 $%s)"
        .formatted(
            perCall.setScale(6, RoundingMode.HALF_UP).toPlainString(),
            perCall.multiply(BigDecimal.valueOf(10_000)).setScale(2, RoundingMode.HALF_UP));
  }

  private static String row(String name, String value) {
    return "| " + name + " | " + value + " |\n";
  }

  private static Map<String, Outcome> byId(List<Outcome> outcomes) {
    return outcomes.stream().collect(Collectors.toMap(Outcome::id, Function.identity()));
  }
}
