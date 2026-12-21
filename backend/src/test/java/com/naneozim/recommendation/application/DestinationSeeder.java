package com.naneozim.recommendation.application;

import com.naneozim.recommendation.infra.ModelFailure;
import com.naneozim.reference.domain.PackingTag;
import com.naneozim.trip.domain.Route;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 미리 만들기(T07). 여행지마다 1~12월을 한 칸씩 순서대로 부르고, 호출 사이에 쉬어 GMS에 몰아치지 않는다. 이미 성공한 칸은 다시 부르지 않으므로 실패한 칸만 다시
 * 돌릴 수 있다. 할당량(429)이나 기능 꺼짐이면 남은 칸을 부르지 않고 멈춘다.
 */
final class DestinationSeeder {

  /** 칸 하나의 태그를 찾는다. 실제로는 DestinationTags(SeedTagSource). */
  @FunctionalInterface
  interface TagSource {
    Answer lookup(String name, Route route, int month);
  }

  /** 칸 하나의 답. destination_profile 행에 known이 들어가므로 태그가 없을 때도 모르는 곳인지 가린다. */
  sealed interface Answer {
    record Tags(boolean known, List<PackingTag> tags) implements Answer {
      public Tags {
        tags = List.copyOf(tags);
      }
    }

    record Failure(ModelFailure reason) implements Answer {}
  }

  @FunctionalInterface
  interface Sleeper {
    void sleep(Duration duration);
  }

  /**
   * @param cells 여행지·월 순서의 칸. 멈췄으면 그 뒤 칸은 이전 결과가 있을 때만 들어 있다
   * @param stoppedBy 멈춘 이유. 끝까지 돌았으면 null
   */
  record Run(List<SeedCell> cells, int calls, int failures, ModelFailure stoppedBy) {}

  private static final Set<ModelFailure> STOPS =
      Set.of(ModelFailure.TOO_MANY_REQUESTS, ModelFailure.OFF);

  private final TagSource source;
  private final Sleeper sleeper;
  private final Duration interval;

  DestinationSeeder(TagSource source, Sleeper sleeper, Duration interval) {
    this.source = source;
    this.sleeper = sleeper;
    this.interval = interval;
  }

  /**
   * @param previous 지난번 결과. 성공한 칸은 그대로 쓴다
   * @param save 칸마다 지금까지의 결과를 받는다. 중간에 끊겨도 다시 돌릴 수 있게 저장한다
   */
  Run run(
      List<SeedDestination> destinations, List<SeedCell> previous, Consumer<List<SeedCell>> save) {
    List<SeedCell> cells = new ArrayList<>();
    int calls = 0;
    int failures = 0;
    ModelFailure stoppedBy = null;
    for (SeedDestination destination : destinations) {
      for (int month = 1; month <= 12; month++) {
        Optional<SeedCell> before = find(previous, destination, month);
        if (stoppedBy != null || before.filter(SeedCell::ok).isPresent()) {
          before.ifPresent(cells::add);
          continue;
        }
        if (calls > 0) {
          sleeper.sleep(interval);
        }
        calls++;
        SeedCell cell = call(destination, month);
        if (!cell.ok()) {
          failures++;
          if (STOPS.contains(cell.failure())) {
            stoppedBy = cell.failure();
          }
        }
        cells.add(cell);
        save.accept(List.copyOf(cells));
      }
    }
    return new Run(List.copyOf(cells), calls, failures, stoppedBy);
  }

  private SeedCell call(SeedDestination destination, int month) {
    return switch (source.lookup(destination.name(), destination.route(), month)) {
      case Answer.Tags tags ->
          SeedCell.found(destination.name(), destination.route(), month, tags.known(), tags.tags());
      case Answer.Failure failure ->
          SeedCell.failed(destination.name(), destination.route(), month, failure.reason());
    };
  }

  private static Optional<SeedCell> find(
      List<SeedCell> cells, SeedDestination destination, int month) {
    return cells.stream().filter(c -> c.isAt(destination, month)).findFirst();
  }
}
