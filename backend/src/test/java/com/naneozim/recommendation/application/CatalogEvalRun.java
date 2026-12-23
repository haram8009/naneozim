package com.naneozim.recommendation.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.naneozim.member.application.Membership;
import com.naneozim.recommendation.application.CatalogEval.Case;
import com.naneozim.recommendation.application.CatalogEval.Outcome;
import com.naneozim.recommendation.application.CatalogEval.Report;
import com.naneozim.recommendation.infra.OpenAiProperties;
import com.naneozim.recommendation.infra.ResponsesClient;
import com.naneozim.recommendation.infra.ResponsesOutcome;
import com.naneozim.recommendation.infra.ResponsesOutcome.Usage;
import com.naneozim.recommendation.infra.ResponsesRequest;
import com.naneozim.reference.application.Catalog;
import com.naneozim.reference.application.CatalogEntry;
import com.naneozim.support.TestcontainersConfiguration;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

/**
 * 이름 매칭 후보 평가(N04). 평가셋을 열 번 돌려 합친 정답률로 판정한다(log 12/23, #328). 실제 GMS를 부르므로 ./gradlew check에서는
 * 건너뛴다. backend/.env를 불러온 셸에서 {@code EVAL_RUN=true ./gradlew test --tests '*CatalogEvalRun'
 * --rerun}으로 돌린다(backend/eval/README.md). {@code EVAL_RUN=report}이면 부르지 않고 저장한 JSON으로 문서의 결과 절만 다시
 * 만든다.
 *
 * <p>실시간 요청과 같은 경로(CatalogSuggestions → ModelCaller → ResponsesClient)로 부른다. 서버 사용자 요청이 아니므로 멤버 확인과
 * 계정당 분당 횟수 제한만 거치지 않는다(T07 미리 만들기와 같은 근거). DB는 실행마다 새 Testcontainers이고, 회차 사이에 저장
 * 행(catalog_suggestion)을 지워 앞 회차 결과에 적중하지 않는다.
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

  @Autowired Catalog catalog;
  @Autowired CatalogSuggestionStore store;
  @Autowired ResponsesClient client;
  @Autowired OpenAiProperties properties;
  @Autowired JsonMapper json;
  @Autowired JdbcClient jdbc;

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
      // 앞 회차가 저장한 결과를 다시 쓰면 모델을 부르지 않는다
      jdbc.sql("delete from catalog_suggestion").update();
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
    CallRateLimiter unlimited =
        new CallRateLimiter() {
          @Override
          boolean tryAcquire(String purpose, long userId) {
            return true;
          }
        };
    CatalogSuggestions suggestions =
        new CatalogSuggestions(
            mock(Membership.class),
            catalog,
            store,
            new ModelCaller(
                recording,
                unlimited,
                json,
                new SimpleMeterRegistry(),
                (id, attempt, req, send) -> send.get()),
            new SimpleMeterRegistry(),
            true);
    CatalogSuggestions.Result result = suggestions.suggest(0L, EVAL_USER, c.input(), true);
    return new Outcome(
        c.id(),
        result.status(),
        result.candidates().stream().map(CatalogEntry::name).toList(),
        result.keepsDetail(),
        recording.usage.inputTokens(),
        recording.usage.outputTokens(),
        recording.latencyMs);
  }

  /** 건마다 모델 호출 한 번의 토큰과 지연을 적어 둔다. */
  private static final class Recording implements ResponsesClient {

    private final ResponsesClient delegate;
    private Usage usage = Usage.NONE;
    private long latencyMs;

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
      return outcome;
    }
  }
}
