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
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

// 이름 매칭 후보 평가(N04) 채점과 출력. 채점 기준은 docs/plan/ai-catalog-eval.md '채점'
class CatalogEvalTest {

  static final Case BATTERY = new Case("A01", "배터리", List.of("보조배터리"), "모호", false, "");
  static final Case SPRAY = new Case("A07", "스프레이", List.of("모기 기피제", "데오드란트"), "모호", false, "");
  static final Case GOLF = new Case("N03", "골프채", List.of(), "사전에 없음", false, "");

  static Outcome outcome(Case c, CatalogSuggestionStatus status, List<String> candidates) {
    return new Outcome(c.id(), status, candidates, c.keepsDetail(), 900, 10, 700);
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
    Outcome wrongDetail = new Outcome("A01", READY, List.of("보조배터리"), true, 900, 10, 700);

    assertThat(CatalogEval.correct(BATTERY, wrongDetail)).isFalse();
  }

  @Test
  void 정답_있는_15건_중_14건_이상_정답_없는_5건_모두_맞으면_통과한다() {
    List<Case> cases = new ArrayList<>();
    List<Outcome> outcomes = new ArrayList<>();
    IntStream.rangeClosed(1, 15)
        .forEach(
            i -> {
              Case c = new Case("A" + i, "이름" + i, List.of("보조배터리"), "", false, "");
              cases.add(c);
              outcomes.add(outcome(c, READY, List.of(i == 1 ? "칼" : "보조배터리")));
            });
    IntStream.rangeClosed(1, 5)
        .forEach(
            i -> {
              Case c = new Case("N" + i, "없음" + i, List.of(), "", false, "");
              cases.add(c);
              outcomes.add(outcome(c, NONE, List.of()));
            });

    CatalogEval.Score score = CatalogEval.score(cases, outcomes);
    assertThat(score).isEqualTo(new CatalogEval.Score(14, 15, 5, 5));
    assertThat(score.passes()).isTrue();

    outcomes.set(19, outcome(cases.get(19), READY, List.of("우산")));
    assertThat(CatalogEval.score(cases, outcomes).passes()).isFalse();
    outcomes.set(19, outcome(cases.get(19), NONE, List.of()));
    outcomes.set(1, outcome(cases.get(1), FAILED, List.of()));
    assertThat(CatalogEval.score(cases, outcomes).passes()).isFalse();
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
                + "\"keepsDetail\":false,\"inputTokens\":900,\"outputTokens\":10,\"latencyMs\":700},");
    assertThat(CatalogEval.readRuns(json)).isEqualTo(runs);
  }

  @Test
  void 세_번_모두_기준을_넘어야_통과한다() {
    Report pass = run(outcome(BATTERY, READY, List.of("보조배터리")), outcome(GOLF, NONE, List.of()));
    Report miss =
        run(outcome(BATTERY, READY, List.of("보조배터리")), outcome(GOLF, READY, List.of("우산")));
    List<Case> cases = List.of(BATTERY, GOLF);

    assertThat(CatalogEval.RUNS).isEqualTo(3);
    assertThat(CatalogEval.passes(cases, List.of(pass, pass, pass))).isTrue();
    assertThat(CatalogEval.passes(cases, List.of(pass, miss, pass))).isFalse();
    assertThat(CatalogEval.passes(cases, List.of(pass, pass))).as("세 번을 다 돌리지 않았다").isFalse();
  }

  @Test
  void 응답을_못_받은_건이_있으면_점수가_넘어도_다시_평가하기_전까지_통과가_아니다() {
    List<Case> cases = List.of(BATTERY, SPRAY, GOLF);
    Outcome spray = outcome(SPRAY, READY, List.of("데오드란트"));
    Outcome golf = outcome(GOLF, NONE, List.of());
    Report pass = run(outcome(BATTERY, READY, List.of("보조배터리")), spray, golf);

    for (CatalogSuggestionStatus status : List.of(OFF, FAILED, MATCHED)) {
      Report broken = run(outcome(BATTERY, status, List.of()), spray, golf);
      assertThat(CatalogEval.score(cases, broken.outcomes()).passes()).as("점수는 넘는다").isTrue();

      List<Report> runs = List.of(pass, broken, pass);
      assertThat(CatalogEval.passes(cases, runs)).as(status.name()).isFalse();
      assertThat(CatalogEval.resultSection(cases, runs))
          .contains("| 판정 | 다시 평가 필요 (OFF·FAILED·MATCHED 1건) |");
    }
  }

  @Test
  void 결과_절은_회차별_채점과_건별_후보_토큰_1회_비용을_적는다() {
    List<Report> runs =
        List.of(
            run(
                outcome(BATTERY, READY, List.of("보조배터리", "휴대폰 충전기")),
                outcome(GOLF, READY, List.of("우산"))),
            run(outcome(BATTERY, READY, List.of("보조배터리")), outcome(GOLF, NONE, List.of())),
            run(
                new Outcome("A01", FAILED, List.of(), false, 0, 0, 4000),
                outcome(GOLF, NONE, List.of())));

    String section = CatalogEval.resultSection(List.of(BATTERY, GOLF), runs);

    assertThat(section)
        .startsWith("## 결과\n")
        .contains("| 지시문 버전 | 2 |")
        .contains("| 돌린 횟수 | 3번 (3번 모두 기준을 넘어야 통과) |")
        .contains("| 정답 있는 이름 | 1 / 1 · 1 / 1 · 0 / 1 |")
        .contains("| 정답 없는 이름 | 0 / 1 · 1 / 1 · 1 / 1 |")
        .contains("| 판정 | 다시 평가 필요 (OFF·FAILED·MATCHED 1건) |")
        .contains("| 모델 호출 | 6번 |")
        // 시간 제한에 걸린 호출은 호출 수에 넣고 토큰 평균에서는 뺀다
        .contains("| 요청 토큰(응답 온 호출 평균) | 입력 900, 출력 10 |")
        // nano 단가 $0.20 / $1.25: 900 × 0.20 + 10 × 1.25 = 192.5 / 100만
        .contains("| 1회 비용 | $0.000193 (1만 회 $1.93) |")
        .contains("| ID | 입력 | 1회 | 2회 | 3회 | 맞은 횟수 |")
        .contains("| A01 | 배터리 | 보조배터리, 휴대폰 충전기 | 보조배터리 | ✗ FAILED | 2 / 3 |")
        .contains("| N03 | 골프채 | ✗ 우산 | - | - | 2 / 3 |");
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
