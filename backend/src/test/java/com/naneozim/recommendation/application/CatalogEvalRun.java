package com.naneozim.recommendation.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.naneozim.carriage.application.CarriageCheck;
import com.naneozim.common.security.LoginAccounts;
import com.naneozim.member.api.AiPreferencesResponse;
import com.naneozim.member.application.AiPreferences;
import com.naneozim.member.application.Membership;
import com.naneozim.recommendation.application.CatalogEval.Case;
import com.naneozim.recommendation.application.CatalogEval.Outcome;
import com.naneozim.recommendation.application.CatalogEval.Report;
import com.naneozim.recommendation.infra.ModelFailure;
import com.naneozim.recommendation.infra.OpenAiProperties;
import com.naneozim.recommendation.infra.ResponsesClient;
import com.naneozim.recommendation.infra.ResponsesOutcome;
import com.naneozim.recommendation.infra.ResponsesOutcome.Failed;
import com.naneozim.recommendation.infra.ResponsesOutcome.Usage;
import com.naneozim.recommendation.infra.ResponsesRequest;
import com.naneozim.reference.application.Catalog;
import com.naneozim.reference.application.CatalogMatch;
import com.naneozim.support.TestcontainersConfiguration;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * 이름 매칭 후보 평가(N04, #734). 평가셋을 열 번 돌려 합친 정답률로 판정한다(log 12/23, #328). 실제 모델을 부르므로 ./gradlew check에서는
 * 건너뛴다. backend/.env를 불러온 셸에서 {@code EVAL_RUN=true ./gradlew test --tests '*CatalogEvalRun'
 * --rerun}으로 돌린다(backend/eval/README.md). {@code EVAL_RUN=report}이면 부르지 않고 저장한 JSON으로 문서의 결과 절만 다시
 * 만든다.
 *
 * <p>짐 추가·수정 화면과 같은 경로(ItemAnalyses → ItemEstimates → ModelCaller → ResponsesClient)로 부른다. 서버 사용자
 * 요청이 아니므로 멤버·동의 확인, 횟수·예산 제한, 반입 판정은 거치지 않는다.
 */
@EnabledIfEnvironmentVariable(named = "EVAL_RUN", matches = "true|report")
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class CatalogEvalRun {

  static final Path CASES = Path.of("src", "test", "resources", "eval", "catalog-suggestions.json");
  static final Path RESULTS = Path.of("eval", "catalog-results.json");
  static final Path DOC = Path.of("..", "docs", "plan", "ai-catalog-eval.md");

  /** 한 회차의 이름을 한 번에 몇 개씩 부르는지. 회차끼리는 겹치지 않는다. */
  static final int CONCURRENCY = 4;

  private static final long EVAL_USER = 0L;

  /** 모델을 부른 끝에 난 실패. 오답으로 센다. 이 밖의 실패(429, 4xx 등)는 평가를 멈춘다. */
  private static final Set<ModelFailure> ANSWERED_WRONG =
      EnumSet.of(
          ModelFailure.TIMEOUT,
          ModelFailure.INCOMPLETE,
          ModelFailure.PARSE_ERROR,
          ModelFailure.REFUSAL,
          ModelFailure.SERVER_ERROR);

  @Autowired Catalog catalog;
  @Autowired ResponsesClient client;
  @Autowired OpenAiProperties properties;
  @Autowired JsonMapper json;

  private final AiPreferences preferences = mock(AiPreferences.class);
  private final CarriageCheck carriage = mock(CarriageCheck.class);

  @BeforeEach
  void setUp() {
    AiPreferencesResponse allowed = mock(AiPreferencesResponse.class);
    when(allowed.textEnabled()).thenReturn(true);
    when(preferences.get(EVAL_USER)).thenReturn(allowed);
    // 항공편이 있는 방이어야 주의 품목을 돌려준다. 판정 내용은 보지 않는다
    when(carriage.planned(anyLong(), anyLong(), anyList())).thenReturn(List.of(Map.of()));
  }

  @Test
  void 평가셋_20건을_열_번_돌려_채점한다() throws Exception {
    List<Case> cases = CatalogEval.readCases(Files.readString(CASES));
    List<Report> runs =
        "report".equals(System.getenv("EVAL_RUN"))
            ? CatalogEval.readRuns(Files.readString(RESULTS))
            : runs(cases);

    Files.createDirectories(RESULTS.getParent());
    Files.writeString(RESULTS, CatalogEval.json(runs));
    Files.writeString(
        DOC,
        CatalogEval.replaceSection(Files.readString(DOC), CatalogEval.resultSection(cases, runs)));

    // Gradle은 표준 출력을 보이지 않으니 실패 메시지로 요약을 보인다
    assertThat(CatalogEval.passes(cases, runs))
        .as("기준 미달: " + CatalogEval.score(cases, runs))
        .isTrue();
  }

  /** 같은 입력도 실행마다 답이 바뀌어 {@link CatalogEval#RUNS}번 돌린다. */
  private List<Report> runs(List<Case> cases) throws Exception {
    List<Report> runs = new ArrayList<>();
    for (int i = 0; i < CatalogEval.RUNS; i++) {
      Report report = run(cases);
      assertThat(report.outcomes()).as("회차마다 모든 건이 모델을 불러야 한다").allMatch(Outcome::called);
      runs.add(report);
    }
    return runs;
  }

  private Report run(List<Case> cases) throws Exception {
    List<Outcome> outcomes = new ArrayList<>();
    try (ExecutorService pool = Executors.newFixedThreadPool(CONCURRENCY)) {
      List<Callable<Outcome>> calls =
          cases.stream().map(c -> (Callable<Outcome>) () -> ask(c)).toList();
      for (Future<Outcome> done : pool.invokeAll(calls)) {
        outcomes.add(done.get());
      }
    }
    return new Report(
        properties.model(),
        LocalDate.now(ZoneId.of("Asia/Seoul")),
        catalog.entries().size(),
        CatalogPrompt.PROMPT_VERSION,
        outcomes);
  }

  private Outcome ask(Case c) {
    Recording recording = new Recording(client);
    // 건마다 새로 만들어 앞 회차의 최근 결과를 다시 쓰지 않는다. 저장(TransactionTemplate)도 하지 않는다
    ItemEstimates estimates =
        new ItemEstimates(
            catalog,
            preferences,
            new RecentEstimates(),
            new ModelCaller(
                recording, json, new SimpleMeterRegistry(), (id, attempt, req, send) -> send.get()),
            mock(LoginAccounts.class),
            mock(TransactionTemplate.class),
            new SimpleMeterRegistry());
    ItemAnalyses analyses =
        new ItemAnalyses(
            mock(Membership.class), catalog, estimates, carriage, new SimpleMeterRegistry());
    ItemAnalyses.Result result =
        analyses
            .analyze(0L, EVAL_USER, List.of(new ItemAnalyses.Line(c.id(), c.input(), 1, null)))
            .getFirst();
    if (recording.failure != null && !ANSWERED_WRONG.contains(recording.failure)) {
      // 한도나 키 문제다. 남은 호출을 계속 보내지 않는다
      throw new IllegalStateException("모델이 답하지 않아 멈춘다: " + recording.failure);
    }
    List<String> candidates = result.candidates().stream().map(CatalogMatch::name).toList();
    return new Outcome(
        c.id(),
        status(result.status(), candidates),
        candidates,
        result.cautionItem() == null ? null : result.cautionItem().name(),
        result.keepsDetail(),
        recording.usage.inputTokens(),
        recording.usage.outputTokens(),
        recording.latencyMs);
  }

  /** 화면 경로는 무게만 알아도 READY다. 채점은 후보만 보므로 후보가 없으면 NONE으로 센다. */
  private static CatalogSuggestionStatus status(ItemAnalysisStatus status, List<String> found) {
    return switch (status) {
      case READY, NONE ->
          found.isEmpty() ? CatalogSuggestionStatus.NONE : CatalogSuggestionStatus.READY;
      case MATCHED -> CatalogSuggestionStatus.MATCHED;
      case FAILED -> CatalogSuggestionStatus.FAILED;
      case OFF, CONSENT_REQUIRED, LIMITED -> CatalogSuggestionStatus.OFF;
    };
  }

  /** 건마다 모델 호출 한 번의 토큰과 지연을 적어 둔다. */
  private static final class Recording implements ResponsesClient {

    private final ResponsesClient delegate;
    private Usage usage = Usage.NONE;
    private long latencyMs;
    private ModelFailure failure;

    Recording(ResponsesClient delegate) {
      this.delegate = delegate;
    }

    @Override
    public boolean isEnabled() {
      return delegate.isEnabled();
    }

    @Override
    public ResponsesOutcome send(ResponsesRequest request, Duration timeout) {
      long start = System.nanoTime();
      ResponsesOutcome outcome = delegate.send(request, timeout);
      latencyMs = (System.nanoTime() - start) / 1_000_000;
      usage = outcome.usage();
      failure = outcome instanceof Failed failed ? failed.failure() : null;
      return outcome;
    }
  }
}
