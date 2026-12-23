package com.naneozim.recommendation.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.recommendation.infra.ModelFailure;
import com.naneozim.recommendation.infra.OpenAiProperties;
import com.naneozim.recommendation.infra.ResponsesClient;
import com.naneozim.support.TestcontainersConfiguration;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.json.JsonMapper;

/**
 * 태그 지시문 평가(BE #318). 지금 지시문으로 30곳 × 12개월을 실제 GMS로 다시 부르고, 검토한 destination-tags.json(정답)과 고치기 전
 * 결과(eval/destination-tags-v2.json, 기존 서비스 결과)를 함께 대조해 eval/agreement.md에 쓴다. 미리 만들기와 같은 경로·간격으로
 * 부르고, 성공한 칸은 다시 부르지 않는다. backend/.env를 불러온 셸에서 {@code TAG_EVAL=true ./gradlew test --tests
 * '*DestinationTagsEvalRun' --rerun}으로 돌린다. 태그 버전을 올리면 eval/destination-tags-v{버전}.json으로 새로 만든다.
 */
@EnabledIfEnvironmentVariable(named = "TAG_EVAL", matches = "true")
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class DestinationTagsEvalRun {

  static final Path DIR = Path.of("seed", "eval");
  static final Path BEFORE = DIR.resolve("destination-tags-v2.json");
  static final Path AFTER = DIR.resolve("destination-tags-v" + TagPrompt.TAG_VERSION + ".json");
  static final Path RESULT = DIR.resolve("agreement.md");

  @Autowired ResponsesClient client;
  @Autowired OpenAiProperties properties;
  @Autowired JsonMapper json;

  @Test
  void 검토한_태그와_지시문_결과의_일치율을_잰다() {
    List<SeedDestination> destinations = SeedDestinations.parse(read(SeedDestinations.DOCUMENT));
    List<SeedCell> answers = SeedOutputs.readJson(read(DestinationSeedRun.CELLS));
    List<SeedCell> previous = Files.exists(AFTER) ? SeedOutputs.readJson(read(AFTER)) : List.of();
    DestinationSeeder seeder =
        new DestinationSeeder(
            source(client, json), DestinationTagsEvalRun::sleep, Duration.ofSeconds(1));

    long start = System.nanoTime();
    DestinationSeeder.Run run = seeder.run(destinations, previous, cells -> {});
    Duration elapsed = Duration.ofNanos(System.nanoTime() - start);
    // 이번에 부르지 않은(이미 성공한) 칸은 지난 결과를 쓴다
    List<SeedCell> after = DestinationSeedRun.merge(destinations, previous, run.cells());
    write(AFTER, SeedOutputs.json(after));

    TagAgreement.Result before =
        TagAgreement.compareV2Tags(answers, SeedOutputs.readJson(read(BEFORE)));
    TagAgreement.Result now = TagAgreement.compare(answers, after);
    write(
        RESULT,
        """
        # 태그 지시문 평가

        정답: `seed/destination-tags.json`(검토 규칙으로 고친 30곳 × 12개월). 만든 코드: `DestinationTagsEvalRun`.

        | 항목 | 값 |
        |---|---|
        | 모델 | %s |
        | 잰 날 | %s |
        | 이번 실행 | 호출 %d번, 실패 %d번, %d초 |

        | 지시문 | 칸 | 전체 일치 | 늘 붙는 태그 일치 | 달마다 태그 일치 | 늘 붙는 태그가 12개월 같은 여행지 |
        |---|---:|---:|---:|---:|---:|
        %s
        %s
        %s
        """
            .formatted(
                properties.model(),
                LocalDate.now(ZoneId.of("Asia/Seoul")),
                run.calls(),
                run.failures(),
                elapsed.toSeconds(),
                before.row("버전 2 (기존 19개, gpt-5.4-nano 저장 결과)"),
                TagAgreement.compareV2Tags(answers, after).row("버전 3 (기존 19개)"),
                now.row("버전 " + TagPrompt.TAG_VERSION + " (전체 24개, 모델 직접 응답)")));

    String summary =
        "calls=%d failures=%d stoppedBy=%s".formatted(run.calls(), run.failures(), run.stoppedBy());
    assertThat(run.stoppedBy()).as(summary).isNull();
    assertThat(after).as(summary).hasSize(destinations.size() * 12).allMatch(SeedCell::ok);
  }

  // 검토한 시드나 이전 달의 고정 태그가 모델의 실제 답을 가리지 않도록 DB를 거치지 않는다.
  static DestinationSeeder.TagSource source(ResponsesClient client, JsonMapper json) {
    var caller =
        new ModelCaller(
            client, json, new SimpleMeterRegistry(), (id, attempt, req, send) -> send.get());
    return (name, route, month) ->
        switch (caller.call(
            0L, TagPrompt.request(name, route, month), TagAnswer.class, Attempt.RETRY)) {
          case ModelResult.Failure<TagAnswer> failed ->
              new DestinationSeeder.Answer.Failure(failed.reason());
          case ModelResult.Success<TagAnswer> success -> {
            TagAnswer answer = success.value();
            if (!answer.isComplete()) {
              yield new DestinationSeeder.Answer.Failure(ModelFailure.PARSE_ERROR);
            }
            yield new DestinationSeeder.Answer.Tags(
                answer.known(), DestinationTags.merge(answer, Optional.empty()).tags());
          }
        };
  }

  private static String read(Path path) {
    try {
      return Files.readString(path);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static void write(Path path, String content) {
    try {
      Files.createDirectories(path.getParent());
      Files.writeString(path, content);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static void sleep(Duration duration) {
    try {
      Thread.sleep(duration);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }
}
