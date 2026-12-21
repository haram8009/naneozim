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

  @Test
  void 결과는_한_줄에_한_건인_JSON으로_쓰고_그대로_다시_읽는다() {
    Report report =
        new Report(
            "gpt-5.4-nano",
            LocalDate.of(2026, 12, 22),
            123,
            1,
            List.of(outcome(BATTERY, READY, List.of("보조배터리")), outcome(GOLF, NONE, List.of())));

    String json = CatalogEval.json(report);

    assertThat(json.lines())
        .contains(
            "{\"id\":\"A01\",\"status\":\"READY\",\"candidates\":[\"보조배터리\"],"
                + "\"keepsDetail\":false,\"inputTokens\":900,\"outputTokens\":10,\"latencyMs\":700},");
    assertThat(CatalogEval.readReport(json)).isEqualTo(report);
  }

  @Test
  void 결과_절은_건별_표와_채점_토큰_1회_비용을_적는다() {
    Report report =
        new Report(
            "gpt-5.4-nano",
            LocalDate.of(2026, 12, 22),
            123,
            1,
            List.of(
                outcome(BATTERY, READY, List.of("보조배터리", "휴대폰 충전기")),
                outcome(GOLF, READY, List.of("우산"))));

    String section = CatalogEval.resultSection(List.of(BATTERY, GOLF), report);

    assertThat(section)
        .startsWith("## 결과\n")
        .contains("| A01 | 배터리 | READY | 보조배터리, 휴대폰 충전기 | false | 맞음 | 900 / 10 | 700 |")
        .contains("| N03 | 골프채 | READY | 우산 | false | 틀림 | 900 / 10 | 700 |")
        .contains("| 정답 있는 이름 | 1 / 1 |")
        .contains("| 정답 없는 이름 | 0 / 1 |")
        .contains("| 판정 | 기준 미달 |")
        .contains("| 요청 토큰(응답 온 호출 평균) | 입력 900, 출력 10 |")
        // nano 단가 $0.20 / $1.25: 900 × 0.20 + 10 × 1.25 = 192.5 / 100만
        .contains("| 1회 비용 | $0.000193 (1만 회 $1.93) |");
  }

  @Test
  void 시간_제한에_걸린_호출은_호출_수에_넣고_토큰_평균에서는_뺀다() {
    Report report =
        new Report(
            "gpt-5.4-nano",
            LocalDate.of(2026, 12, 22),
            123,
            1,
            List.of(
                new Outcome("A01", FAILED, List.of(), false, 0, 0, 4000),
                outcome(GOLF, NONE, List.of())));

    String section = CatalogEval.resultSection(List.of(BATTERY, GOLF), report);

    assertThat(section)
        .contains("| 모델 호출 | 2번 |")
        .contains("| 요청 토큰(응답 온 호출 평균) | 입력 900, 출력 10 |")
        .contains("| A01 | 배터리 | FAILED | - | false | 틀림 | 0 / 0 | 4000 |");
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
