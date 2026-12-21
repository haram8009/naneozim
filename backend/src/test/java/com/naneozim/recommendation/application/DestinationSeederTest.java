package com.naneozim.recommendation.application;

import static com.naneozim.reference.domain.PackingTag.HOT;
import static com.naneozim.reference.domain.PackingTag.WATER;
import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.recommendation.application.DestinationSeeder.Answer;
import com.naneozim.recommendation.application.DestinationSeeder.Run;
import com.naneozim.recommendation.infra.ModelFailure;
import com.naneozim.trip.domain.Route;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

// 미리 만들기 스크립트(T07): 여행지 × 12개월을 순서대로 한 칸씩 부르고, 실패한 칸만 다시 돌린다
class DestinationSeederTest {

  static final SeedDestination OKINAWA =
      new SeedDestination("오키나와", Route.INTERNATIONAL, List.of("오키나와", "나하", "okinawa"));
  static final SeedDestination JEJU =
      new SeedDestination("제주", Route.DOMESTIC, List.of("제주", "jeju"));

  record Call(String name, Route route, int month) {}

  final List<Call> calls = new ArrayList<>();
  final List<Duration> sleeps = new ArrayList<>();
  final List<List<SeedCell>> saved = new ArrayList<>();

  DestinationSeeder seeder(DestinationSeeder.TagSource source) {
    return new DestinationSeeder(
        (name, route, month) -> {
          calls.add(new Call(name, route, month));
          return source.lookup(name, route, month);
        },
        sleeps::add,
        Duration.ofSeconds(1));
  }

  @Test
  void 여행지마다_1월부터_12월까지_대표_이름으로_한_칸씩_순서대로_부르고_사이마다_쉰다() {
    Run run =
        seeder((name, route, month) -> new Answer.Tags(true, List.of(HOT)))
            .run(List.of(OKINAWA, JEJU), List.of(), saved::add);

    assertThat(calls).hasSize(24);
    assertThat(calls.getFirst()).isEqualTo(new Call("오키나와", Route.INTERNATIONAL, 1));
    assertThat(calls.get(11)).isEqualTo(new Call("오키나와", Route.INTERNATIONAL, 12));
    assertThat(calls.get(12)).isEqualTo(new Call("제주", Route.DOMESTIC, 1));
    assertThat(sleeps).hasSize(23).containsOnly(Duration.ofSeconds(1));
    assertThat(run.calls()).isEqualTo(24);
    assertThat(run.failures()).isZero();
    assertThat(run.stoppedBy()).isNull();
    assertThat(run.cells()).hasSize(24).allMatch(SeedCell::ok);
    assertThat(run.cells().getFirst())
        .isEqualTo(SeedCell.found("오키나와", Route.INTERNATIONAL, 1, true, List.of(HOT)));
    // 칸마다 저장해 중간에 끊겨도 다시 돌릴 수 있다
    assertThat(saved).hasSize(24);
    assertThat(saved.getLast()).isEqualTo(run.cells());
  }

  @Test
  void 실패한_칸은_이유와_함께_남기고_다음_칸으로_간다() {
    Run run =
        seeder(
                (name, route, month) ->
                    month == 3
                        ? new Answer.Failure(ModelFailure.TIMEOUT)
                        : new Answer.Tags(false, List.of()))
            .run(List.of(JEJU), List.of(), saved::add);

    assertThat(run.calls()).isEqualTo(12);
    assertThat(run.failures()).isEqualTo(1);
    assertThat(run.cells().get(2))
        .isEqualTo(SeedCell.failed("제주", Route.DOMESTIC, 3, ModelFailure.TIMEOUT));
    assertThat(run.cells().get(3).ok()).isTrue();
  }

  @Test
  void 다시_돌리면_성공한_칸은_그대로_두고_실패하거나_없는_칸만_부른다() {
    List<SeedCell> previous = new ArrayList<>();
    for (int month = 1; month <= 12; month++) {
      previous.add(
          month == 5
              ? SeedCell.failed("제주", Route.DOMESTIC, 5, ModelFailure.SERVER_ERROR)
              : SeedCell.found("제주", Route.DOMESTIC, month, true, List.of(WATER)));
    }

    Run run =
        seeder((name, route, month) -> new Answer.Tags(true, List.of(HOT)))
            .run(List.of(JEJU, OKINAWA), previous, saved::add);

    assertThat(calls).hasSize(13);
    assertThat(calls.getFirst()).isEqualTo(new Call("제주", Route.DOMESTIC, 5));
    assertThat(run.cells()).hasSize(24);
    assertThat(run.cells().get(4))
        .isEqualTo(SeedCell.found("제주", Route.DOMESTIC, 5, true, List.of(HOT)));
    assertThat(run.cells().get(0).tags()).containsExactly(WATER);
  }

  @Test
  void 할당량_429나_기능_꺼짐이면_남은_칸을_부르지_않고_멈춘다() {
    Run run =
        seeder(
                (name, route, month) ->
                    month == 2
                        ? new Answer.Failure(ModelFailure.TOO_MANY_REQUESTS)
                        : new Answer.Tags(true, List.of(HOT)))
            .run(List.of(JEJU, OKINAWA), List.of(), saved::add);

    assertThat(calls).hasSize(2);
    assertThat(run.stoppedBy()).isEqualTo(ModelFailure.TOO_MANY_REQUESTS);
    assertThat(run.cells()).hasSize(2);
    assertThat(run.cells().get(1).failure()).isEqualTo(ModelFailure.TOO_MANY_REQUESTS);

    calls.clear();
    Run off =
        seeder((name, route, month) -> new Answer.Failure(ModelFailure.OFF))
            .run(List.of(JEJU), List.of(), saved::add);
    assertThat(calls).hasSize(1);
    assertThat(off.stoppedBy()).isEqualTo(ModelFailure.OFF);
  }
}
