package com.naneozim.recommendation.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
   * @param latencyMs 모델 호출 한 번에 걸린 시간
   */
  record Outcome(
      String id,
      CatalogSuggestionStatus status,
      List<String> candidates,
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

  /** 정답 있는 이름 answered/answeredTotal, 정답 없는 이름 empty/emptyTotal. */
  record Score(int answered, int answeredTotal, int empty, int emptyTotal) {

    /** 작업표 N06: 정답 있는 15건 중 14건 이상, 정답 없는 5건 모두. */
    boolean passes() {
      return answered >= answeredTotal - 1 && empty == emptyTotal;
    }
  }

  /** 공식 표준 단가(ai-packing.md 6장), 100만 토큰당 달러. */
  private record Price(BigDecimal input, BigDecimal output) {}

  private static final Map<String, Price> PRICES =
      Map.of(
          "nano", new Price(new BigDecimal("0.20"), new BigDecimal("1.25")),
          "mini", new Price(new BigDecimal("0.75"), new BigDecimal("4.50")));

  private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

  private static final JsonMapper JSON = JsonMapper.builder().build();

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
  static Score score(List<Case> cases, List<Outcome> outcomes) {
    Map<String, Outcome> byId = byId(outcomes);
    int answered = 0;
    int answeredTotal = 0;
    int empty = 0;
    int emptyTotal = 0;
    for (Case c : cases) {
      boolean ok = Optional.ofNullable(byId.get(c.id())).map(o -> correct(c, o)).orElse(false);
      if (c.hasAnswer()) {
        answeredTotal++;
        answered += ok ? 1 : 0;
      } else {
        emptyTotal++;
        empty += ok ? 1 : 0;
      }
    }
    return new Score(answered, answeredTotal, empty, emptyTotal);
  }

  /** 머리 줄 하나 뒤에 한 줄에 한 건. 다시 돌렸을 때 바뀐 건만 diff에 보인다. */
  static String json(Report report) {
    String head =
        "{\"model\":%s,\"ranOn\":\"%s\",\"catalogSize\":%d,\"promptVersion\":%d,\"outcomes\":["
            .formatted(
                JSON.writeValueAsString(report.model()),
                report.ranOn(),
                report.catalogSize(),
                report.promptVersion());
    return report.outcomes().stream()
        .map(JSON::writeValueAsString)
        .collect(Collectors.joining(",\n", head + "\n", "\n]}\n"));
  }

  static Report readReport(String json) {
    return JSON.readValue(json, Report.class);
  }

  static String resultSection(List<Case> cases, Report report) {
    Map<String, Outcome> byId = byId(report.outcomes());
    Score score = score(cases, report.outcomes());
    List<Outcome> called = report.outcomes().stream().filter(Outcome::called).toList();
    List<Outcome> answered = called.stream().filter(o -> o.inputTokens() > 0).toList();
    double avgIn = answered.stream().mapToInt(Outcome::inputTokens).average().orElse(0);
    double avgOut = answered.stream().mapToInt(Outcome::outputTokens).average().orElse(0);
    StringBuilder md = new StringBuilder("## 결과\n\n");
    md.append(
        "`CatalogEvalRun`이 실제 서비스 경로(`CatalogSuggestions` → `ModelCaller`)로 빈 DB에서 돌려 만들었다."
            + " 건별 원본은 [catalog-results.json](../../backend/eval/catalog-results.json)이고, 이 절은 그 JSON에서 만든다."
            + " 돌리는 법은 [backend/eval/README.md](../../backend/eval/README.md).\n\n");
    md.append("| 항목 | 값 |\n|---|---|\n");
    md.append(row("모델", report.model()));
    md.append(row("돌린 날", report.ranOn().toString()));
    md.append(row("보낸 품목 수", String.valueOf(report.catalogSize())));
    md.append(row("지시문 버전", String.valueOf(report.promptVersion())));
    md.append(row("정답 있는 이름", score.answered() + " / " + score.answeredTotal()));
    md.append(row("정답 없는 이름", score.empty() + " / " + score.emptyTotal()));
    md.append(row("판정", score.passes() ? "통과" : "기준 미달"));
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
    md.append(row("1회 비용", cost(report.model(), answered)));
    md.append("\n| ID | 입력 | 상태 | 후보 | keepsDetail | 채점 | 토큰(입력 / 출력) | 지연(ms) |\n");
    md.append("|---|---|---|---|---|---|---:|---:|\n");
    for (Case c : cases) {
      Outcome o = byId.get(c.id());
      if (o == null) {
        md.append("| %s | %s | 돌리지 않음 | | | 틀림 | | |\n".formatted(c.id(), c.input()));
        continue;
      }
      md.append(
          "| %s | %s | %s | %s | %s | %s | %d / %d | %d |\n"
              .formatted(
                  c.id(),
                  c.input(),
                  o.status(),
                  o.candidates().isEmpty() ? "-" : String.join(", ", o.candidates()),
                  o.keepsDetail(),
                  correct(c, o) ? "맞음" : "틀림",
                  o.inputTokens(),
                  o.outputTokens(),
                  o.latencyMs()));
    }
    return md.toString();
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
