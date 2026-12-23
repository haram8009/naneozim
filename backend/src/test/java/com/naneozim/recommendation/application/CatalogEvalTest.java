package com.naneozim.recommendation.application;

import static com.naneozim.recommendation.application.CatalogSuggestionStatus.FAILED;
import static com.naneozim.recommendation.application.CatalogSuggestionStatus.MATCHED;
import static com.naneozim.recommendation.application.CatalogSuggestionStatus.NONE;
import static com.naneozim.recommendation.application.CatalogSuggestionStatus.OFF;
import static com.naneozim.recommendation.application.CatalogSuggestionStatus.READY;
import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.recommendation.application.CatalogEval.Case;
import com.naneozim.recommendation.application.CatalogEval.Outcome;
import com.naneozim.recommendation.application.CatalogEval.Report;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

// 이름 매칭 후보 평가(N04) 채점과 출력. 채점 기준은 docs/plan/ai-catalog-eval.md '채점'
class CatalogEvalTest {

  static final Case BATTERY = new Case("A01", "배터리", List.of("보조배터리"), "모호", false, "");
  static final Case SPRAY = new Case("A07", "스프레이", List.of("모기 기피제", "데오드란트"), "모호", false, "");
  static final Case GOLF = new Case("N03", "골프채", List.of(), "사전에 없음", false, "");

  static Outcome outcome(Case c, CatalogSuggestionStatus status, List<String> candidates) {
    return new Outcome(c.id(), status, candidates, null, c.keepsDetail(), 900, 10, 700);
  }

  @Test
  void 평가셋_파일을_읽는다() throws IOException {
    List<Case> cases =
        CatalogEval.readCases(
            Files.readString(Path.of("src/test/resources/eval/catalog-suggestions.json")));

    assertThat(cases).hasSize(20);
    assertThat(cases.getFirst()).extracting(Case::id, Case::input).containsExactly("A01", "배터리");
    assertThat(cases.stream().filter(Case::hasAnswer)).hasSize(15);
  }

  @Test
  void 정답_있는_이름은_READY이고_정답_중_하나가_상위_3개_안에_있으면_맞다() {
    assertThat(CatalogEval.correct(SPRAY, outcome(SPRAY, READY, List.of("향수", "데오드란트")))).isTrue();
    assertThat(
            CatalogEval.correct(
                BATTERY, outcome(BATTERY, READY, List.of("휴대폰 충전기", "노트북 충전기", "카메라"))))
        .isFalse();
  }

  @Test
  void OFF_FAILED_MATCHED는_정답이_있어도_없어도_맞지_않다() {
    for (CatalogSuggestionStatus status : List.of(OFF, FAILED, MATCHED)) {
      assertThat(CatalogEval.correct(BATTERY, outcome(BATTERY, status, List.of("보조배터리"))))
          .as(status.name())
          .isFalse();
      assertThat(CatalogEval.correct(GOLF, outcome(GOLF, status, List.of())))
          .as(status.name())
          .isFalse();
    }
  }

  @Test
  void 정답_없는_이름은_NONE이고_후보가_비어야_맞다() {
    assertThat(CatalogEval.correct(GOLF, outcome(GOLF, NONE, List.of()))).isTrue();
    assertThat(CatalogEval.correct(GOLF, outcome(GOLF, READY, List.of("우산")))).isFalse();
  }

  @Test
  void keepsDetail이_다르면_후보가_맞아도_틀리다() {
    Outcome wrongDetail = new Outcome("A01", READY, List.of("보조배터리"), null, true, 900, 10, 700);

    assertThat(CatalogEval.correct(BATTERY, wrongDetail)).isFalse();
  }

  static List<Report> runs(int count, Report report) {
    return Collections.nCopies(count, report);
  }

  static List<Report> runs(int firstCount, Report first, Report rest) {
    return Stream.concat(
            runs(firstCount, first).stream(), runs(CatalogEval.RUNS - firstCount, rest).stream())
        .toList();
  }

  @Test
  void 정답_있는_이름과_없는_이름이_각각_95퍼센트_이상_맞으면_통과한다() {
    List<Case> cases =
        IntStream.rangeClosed(1, 5)
            .mapToObj(i -> new Case("N" + i, "없음" + i, List.of(), "", false, ""))
            .toList();
    Report right =
        run(cases.stream().map(c -> outcome(c, NONE, List.of())).toArray(Outcome[]::new));
    // 첫 이름 하나만 틀린다
    Report miss =
        run(
            cases.stream()
                .map(
                    c ->
                        c == cases.getFirst()
                            ? outcome(c, READY, List.of("우산"))
                            : outcome(c, NONE, List.of()))
                .toArray(Outcome[]::new));

    assertThat(CatalogEval.RUNS).isEqualTo(10);
    assertThat(CatalogEval.passes(cases, runs(10, right))).isTrue();
    assertThat(CatalogEval.passes(cases, runs(2, miss, right))).as("48 / 50").isTrue();
    assertThat(CatalogEval.passes(cases, runs(3, miss, right))).as("47 / 50").isFalse();
    assertThat(CatalogEval.passes(cases, runs(9, right))).as("열 번을 다 돌리지 않았다").isFalse();
  }

  @Test
  void 전체가_95퍼센트를_넘어도_열_번_중_여덟_번을_못_맞힌_이름이_있으면_통과가_아니다() {
    List<Case> cases =
        IntStream.rangeClosed(1, 15)
            .mapToObj(i -> new Case("A" + i, "이름" + i, List.of("보조배터리"), "", false, ""))
            .toList();
    Report right =
        run(cases.stream().map(c -> outcome(c, READY, List.of("보조배터리"))).toArray(Outcome[]::new));
    Report miss =
        run(
            cases.stream()
                .map(c -> outcome(c, READY, List.of(c == cases.getFirst() ? "칼" : "보조배터리")))
                .toArray(Outcome[]::new));

    assertThat(CatalogEval.passes(cases, runs(2, miss, right))).isTrue();
    assertThat(CatalogEval.passes(cases, runs(3, miss, right)))
        .as("147 / 150, A1은 7 / 10")
        .isFalse();
    assertThat(CatalogEval.score(cases, runs(3, miss, right)).weak()).containsExactly("A1");
  }

  static Report run(Outcome... outcomes) {
    return new Report("gpt-5.4-nano", LocalDate.of(2026, 12, 22), 123, 2, List.of(outcomes));
  }

  @Test
  void 결과는_회차마다_한_줄에_한_건인_JSON으로_쓰고_그대로_다시_읽는다() {
    List<Report> runs =
        List.of(
            run(outcome(BATTERY, READY, List.of("보조배터리")), outcome(GOLF, NONE, List.of())),
            run(outcome(BATTERY, READY, List.of("칼")), outcome(GOLF, NONE, List.of())));

    String json = CatalogEval.json(runs);

    assertThat(json.lines())
        .contains(
            "{\"id\":\"A01\",\"status\":\"READY\",\"candidates\":[\"보조배터리\"],"
                + "\"caution\":null,\"keepsDetail\":false,\"inputTokens\":900,\"outputTokens\":10,\"latencyMs\":700},");
    assertThat(CatalogEval.readRuns(json)).isEqualTo(runs);
  }

  @Test
  void FAILED는_오답으로_센다() {
    List<Case> cases = List.of(BATTERY);
    Report failed = run(outcome(BATTERY, FAILED, List.of()));
    Report right = run(outcome(BATTERY, READY, List.of("보조배터리")));

    assertThat(CatalogEval.score(cases, runs(1, failed, right)))
        .isEqualTo(new CatalogEval.Score(9, 10, 0, 0, List.of()));
    assertThat(CatalogEval.passes(cases, runs(1, failed, right))).as("9 / 10").isFalse();
  }

  @Test
  void OFF나_MATCHED가_있으면_모델을_평가한_것이_아니라_다시_평가한다() {
    List<Case> cases =
        IntStream.rangeClosed(1, 5)
            .mapToObj(i -> new Case("N" + i, "없음" + i, List.of(), "", false, ""))
            .toList();
    Report right =
        run(cases.stream().map(c -> outcome(c, NONE, List.of())).toArray(Outcome[]::new));
    for (CatalogSuggestionStatus status : List.of(OFF, MATCHED)) {
      Report broken =
          run(
              cases.stream()
                  .map(c -> outcome(c, c == cases.getFirst() ? status : NONE, List.of()))
                  .toArray(Outcome[]::new));
      List<Report> runs = runs(1, broken, right);

      assertThat(CatalogEval.score(cases, runs).passes()).as("점수는 넘는다").isTrue();
      assertThat(CatalogEval.passes(cases, runs)).as(status.name()).isFalse();
      assertThat(CatalogEval.resultSection(cases, runs))
          .contains("| 판정 | 다시 평가 필요 (OFF·MATCHED 1건) |");
    }
  }

  @Test
  void 결과_절은_채점과_이름별_답의_횟수와_1회_비용을_적는다() {
    List<Report> runs =
        List.of(
            run(
                outcome(BATTERY, READY, List.of("보조배터리", "휴대폰 충전기")),
                outcome(GOLF, READY, List.of("우산"))),
            run(outcome(BATTERY, READY, List.of("보조배터리")), outcome(GOLF, NONE, List.of())),
            run(outcome(BATTERY, READY, List.of("보조배터리")), outcome(GOLF, NONE, List.of())),
            run(
                new Outcome("A01", FAILED, List.of(), "보조배터리", false, 0, 0, 6000),
                outcome(GOLF, NONE, List.of())));

    String section = CatalogEval.resultSection(List.of(BATTERY, GOLF), runs);

    assertThat(section)
        .startsWith("## 결과\n")
        .contains("| 지시문 버전 | 2 |")
        .contains("| 이름마다 부른 횟수 | 4번 (기준 10번) |")
        .contains("| 정답 있는 이름 | 3 / 4 (75.0%) |")
        .contains("| 정답 없는 이름 | 3 / 4 (75.0%) |")
        .contains("| 80%를 못 맞힌 이름 | A01, N03 |")
        .contains("| 응답 실패(FAILED) | 1번 |")
        .contains("| 판정 | 기준 미달 |")
        .contains("| 모델 호출 | 8번 |")
        // 시간 제한에 걸린 호출은 호출 수에 넣고 토큰 평균에서는 뺀다
        .contains("| 요청 토큰(응답 온 호출 평균) | 입력 900, 출력 10 |")
        // nano 단가 $0.20 / $1.25: 900 × 0.20 + 10 × 1.25 = 192.5 / 100만
        .contains("| 1회 비용 | $0.000193 (1만 회 $1.93) |")
        .contains("| ID | 입력 | 답(횟수) | 맞은 횟수 | 주의 품목(횟수) |")
        .contains(
            "| A01 | 배터리 | 보조배터리 (2)<br>보조배터리, 휴대폰 충전기 (1)<br>✗ FAILED (1) | 3 / 4 | - (3)<br>보조배터리 (1) |")
        .contains("| N03 | 골프채 | - (3)<br>✗ 우산 (1) | 3 / 4 | - (4) |");
  }

  @Test
  void 결과_절은_문서의_예전_결과_절을_바꾸고_없으면_끝에_붙인다() {
    String doc = "# 제목\n\n## 채점\n\n본문\n";

    String once = CatalogEval.replaceSection(doc, "## 결과\n\n첫째\n");
    String twice = CatalogEval.replaceSection(once, "## 결과\n\n둘째\n");

    assertThat(once).isEqualTo("# 제목\n\n## 채점\n\n본문\n\n## 결과\n\n첫째\n");
    assertThat(twice).isEqualTo("# 제목\n\n## 채점\n\n본문\n\n## 결과\n\n둘째\n");
  }
}
