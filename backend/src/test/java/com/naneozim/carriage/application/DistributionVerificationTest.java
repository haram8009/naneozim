package com.naneozim.carriage.application;

import static com.naneozim.carriage.application.DistributionSolver.Status.*;
import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.baggage.domain.BaggageValues;
import com.naneozim.carriage.application.DistributionInputs.*;
import com.naneozim.carriage.application.DistributionSolver.*;
import com.naneozim.item.domain.ItemLocation;
import com.naneozim.trip.domain.Route;
import java.util.List;
import org.junit.jupiter.api.Test;

class DistributionVerificationTest {
  @Test
  void 전수_계산은_기내_여유로_위탁_초과를_상쇄하지_않는다() {
    var a = new Person(10, BaggageValues.flight(7000, 15000, 0), 0, 13200, 13200);
    var b = new Person(20, BaggageValues.flight(7000, 15000, 0), 0, 14000, 14000);
    var choices =
        List.of(
            new Choice(10, ItemLocation.CHECKED, null, List.of()),
            new Choice(20, ItemLocation.CHECKED, null, List.of()));
    var rows =
        List.of(
            new Row(101, 0, null, 1, 1500, choices, false),
            new Row(102, 0, null, 1, 800, choices, false));
    var input = new Snapshot(Route.INTERNATIONAL, List.of(), List.of(), false, List.of(a, b), rows);
    assertThat(DistributionOracle.solve(input))
        .isEqualTo(
            new Result(
                OPTIMAL,
                List.of(
                    new Assignment(101, 10, ItemLocation.CHECKED),
                    new Assignment(102, 20, ItemLocation.CHECKED))));
  }

  @Test
  void 계산_차단과_미확인_행_제외도_대조한다() {
    var input = DistributionSamples.representative();
    var people = input.people().subList(0, 2);
    var unknown = new Row(2, 0, null, 1, 100, List.of(), true);
    var valid =
        new Row(
            1, 0, null, 1, 100, List.of(new Choice(1, ItemLocation.CABIN, null, List.of())), false);
    for (var s :
        List.of(
            new Snapshot(Route.INTERNATIONAL, List.of(1L), List.of(1L), false, people, List.of()),
            new Snapshot(Route.INTERNATIONAL, List.of(), List.of(), true, people, List.of()),
            new Snapshot(
                Route.INTERNATIONAL, List.of(), List.of(), false, people, List.of(unknown)),
            new Snapshot(
                Route.INTERNATIONAL,
                List.of(),
                List.of(),
                false,
                people,
                List.of(valid, unknown)))) {
      assertThat(DistributionSolver.solve(s)).isEqualTo(DistributionOracle.solve(s));
    }
  }

  @Test
  void 세_명_여덟_행_이하에서_독립_전수_계산과_배정까지_일치한다() {
    int optimal = 0, noChoice = 0, conflicts = 0;
    for (int seed = 0; seed < 300; seed++) {
      var input = DistributionSamples.small(seed);
      var expected = DistributionOracle.solve(input);
      if (expected.status() == OPTIMAL) optimal++;
      else if (input.rows().stream().anyMatch(row -> row.choices().isEmpty())) noChoice++;
      else conflicts++;
      assertThat(DistributionSolver.solve(input)).as("seed=%s", seed).isEqualTo(expected);
    }
    System.out.printf("optimal=%d empty=%d conflicts=%d%n", optimal, noChoice, conflicts);
    assertThat(optimal).isPositive();
    assertThat(noChoice).isPositive();
    assertThat(conflicts).isPositive();
  }

  @Test
  void 세_명_여덟_행의_모든_위치를_허용하면_전체_조합에서_최적이다() {
    var people = new java.util.ArrayList<Person>();
    var choices = new java.util.ArrayList<Choice>();
    for (int i = 1; i <= 3; i++) {
      people.add(new Person(i, BaggageValues.flight(1000, 2000, 0), i * 100, 0, i * 100));
      choices.add(new Choice(i, ItemLocation.CABIN, null, List.of()));
      choices.add(new Choice(i, ItemLocation.CHECKED, null, List.of()));
    }
    var rows = new java.util.ArrayList<Row>();
    for (long g : List.of(1281L, 812L, 778L, 1973L, 1041L, 953L, 1762L, 665L))
      rows.add(new Row(rows.size() + 1, 0, null, 1, g, choices, false));
    var input = new Snapshot(Route.INTERNATIONAL, List.of(), List.of(), false, people, rows);
    var result = DistributionSolver.solve(input);
    assertThat(result.status()).isEqualTo(OPTIMAL);
    assertThat(result).isEqualTo(DistributionOracle.solve(input));
  }

  @Test
  void 여섯_명_스무_행은_삼_초_안에_최적해를_반복해서_찾는다() {
    var input = DistributionSamples.representative();
    var result = DistributionSamples.timed(input);
    DistributionSamples.verify(input, result);
    assertThat(DistributionSamples.timed(input)).isEqualTo(result);
  }
}
