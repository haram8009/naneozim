package com.naneozim.recommendation.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.recommendation.domain.DestinationProfileRepository;
import com.naneozim.recommendation.infra.OpenAiProperties;
import com.naneozim.recommendation.infra.ResponsesClient;
import com.naneozim.support.TestcontainersConfiguration;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.json.JsonMapper;

/**
 * 미리 만들기 스크립트(T07). 실제 GMS를 부르므로 ./gradlew check에서는 건너뛴다. backend/.env를 불러온 셸에서 {@code
 * SEED_RUN=true ./gradlew test --tests '*DestinationSeedRun' --rerun}으로
 * 돌린다(backend/seed/README.md). 이미 성공한 칸은 다시 부르지 않으니 실패한 칸이 있으면 같은 명령을 다시 돌린다.
 *
 * <p>DB는 실행마다 새 Testcontainers라 예전 캐시 행에 적중하지 않는다.
 */
@EnabledIfEnvironmentVariable(named = "SEED_RUN", matches = "true")
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class DestinationSeedRun {

  static final Path CELLS = Path.of("seed", "destination-tags.json");
  static final Path REVIEWS = Path.of("seed", "destination-reviews.json");

  /** 적재 마이그레이션. main에 들어간 뒤 JSON이나 검토일을 고치면 다음 번호로 바꿔 새 파일로 만든다. 모든 행을 같은 키로 덮으므로 바뀐 칸만 바뀐다. */
  static final Path SQL =
      Path.of(
          "src", "main", "resources", "db", "migration", "V15__destination_profile_seed_v2.sql");

  static final Path REVIEW = Path.of("..", "docs", "plan", "ai-destination-tags.md");

  @Autowired DestinationProfileRepository profiles;
  @Autowired DestinationProfileStore store;
  @Autowired ResponsesClient client;
  @Autowired OpenAiProperties properties;
  @Autowired JsonMapper json;

  @Test
  void 미리_만들_여행지의_12개월_태그를_만든다() throws IOException {
    List<SeedDestination> everyDestination =
        SeedDestinations.parse(read(SeedDestinations.DOCUMENT));
    List<SeedDestination> destinations =
        SeedDestinations.select(everyDestination, System.getenv("SEED_ONLY"));
    List<SeedCell> previous = Files.exists(CELLS) ? SeedOutputs.readJson(read(CELLS)) : List.of();
    Duration interval =
        Duration.ofMillis(
            Long.parseLong(Optional.ofNullable(System.getenv("SEED_INTERVAL_MS")).orElse("1000")));
    DestinationSeeder seeder =
        new DestinationSeeder(
            SeedTagSource.of(profiles, store, client, json), DestinationSeedRun::sleep, interval);

    long start = System.nanoTime();
    DestinationSeeder.Run run =
        seeder.run(
            destinations,
            previous,
            cells -> write(CELLS, SeedOutputs.json(merge(everyDestination, previous, cells))));
    Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

    List<SeedCell> all = merge(everyDestination, previous, run.cells());
    write(CELLS, SeedOutputs.json(all));
    Map<String, LocalDate> reviews = SeedOutputs.readReviews(read(REVIEWS));
    write(SQL, SeedOutputs.sql(everyDestination, all, reviews));
    write(
        REVIEW,
        SeedOutputs.reviewTable(
            everyDestination,
            all,
            reviews,
            new SeedOutputs.Summary(
                properties.model(),
                LocalDate.now(ZoneId.of("Asia/Seoul")),
                run.calls(),
                run.failures(),
                elapsed)));
    // Gradle은 표준 출력을 보이지 않으니 실패 메시지로 요약을 보인다. 실패한 칸이 남으면 다시 돌린다
    String summary =
        "calls=%d failures=%d stoppedBy=%s elapsed=%ds ok=%d/%d"
            .formatted(
                run.calls(),
                run.failures(),
                run.stoppedBy(),
                elapsed.toSeconds(),
                all.stream().filter(SeedCell::ok).count(),
                everyDestination.size() * 12);
    assertThat(run.stoppedBy()).as("할당량이나 기능 꺼짐으로 멈췄다: " + summary).isNull();
    assertThat(run.cells())
        .as("이번에 돌린 여행지에 성공하지 못한 칸이 있다. 같은 명령으로 다시 돌린다: " + summary)
        .hasSize(destinations.size() * 12)
        .allMatch(SeedCell::ok);
  }

  /** 이번에 돌리지 않은 여행지의 지난 결과는 그대로 둔다. 순서는 여행지 목록·월 순서로 맞춘다. */
  static List<SeedCell> merge(
      List<SeedDestination> order, List<SeedCell> previous, List<SeedCell> current) {
    return order.stream()
        .flatMap(
            d ->
                IntStream.rangeClosed(1, 12)
                    .mapToObj(
                        m ->
                            current.stream()
                                .filter(c -> c.isAt(d, m))
                                .findFirst()
                                .or(() -> previous.stream().filter(c -> c.isAt(d, m)).findFirst())))
        .flatMap(Optional::stream)
        .toList();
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
