package com.naneozim.carriage.application;

import static com.naneozim.carriage.application.DistributionSolver.*;
import static com.naneozim.carriage.application.DistributionSolver.Status.*;
import static com.naneozim.item.domain.ItemLocation.*;
import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.baggage.domain.BaggageValues;
import com.naneozim.carriage.application.DistributionInputs.*;
import com.naneozim.trip.domain.Route;
import java.util.List;
import org.junit.jupiter.api.Test;

class DistributionSolverTest {
  private final Choice a = new Choice(1, CABIN, null, List.of());
  private final Choice b = new Choice(2, CABIN, null, List.of());
  private final Choice hold = new Choice(2, CHECKED, null, List.of());
  private final List<Person> team = List.of(fly(1, 1000, 500), fly(2, 200, 1500));

  @Test
  void 기내와_위탁을_따로_세고_행을_나누지_않는다() {
    var s = input(team, row(1, 900, a, b, hold), row(2, 1200, a, b, hold));
    var result = solve(s);
    assertThat(result.status()).isEqualTo(OPTIMAL);
    assertThat(result.assignments())
        .containsExactly(new Assignment(1, 1, CABIN), new Assignment(2, 2, CHECKED));
    assertThat(solve(s, 0).status()).isEqualTo(TIMEOUT);
  }

  @Test
  void 초과가_같으면_최소여유를_늘리고_동점은_짐과_멤버와_위치순이다() {
    var s = input(team, row(1, 200, a, b, hold));
    assertThat(solve(s).assignments().getFirst().memberId()).isEqualTo(2);
    var tie =
        input(
            List.of(fly(1, 1000, 1000), fly(2, 1000, 1000)),
            row(1, 500, a, b, hold),
            row(2, 500, a, b, hold));
    var result = solve(tie);
    assertThat(result.assignments())
        .containsExactly(new Assignment(1, 1, CABIN), new Assignment(2, 2, CABIN));
    assertThat(solve(tie)).isEqualTo(result);
  }

  @Test
  void 품목_개수와_다른_품목의_용량도_공동_한도를_넘지_않는다() {
    var one = new Choice(1, CABIN, 1, List.of());
    var spray = new Choice(1, CABIN, null, List.of(new Volume("AEROSOL", 60, 100)));
    var s = input(team, row(1, 100, one), row(2, 100, one));
    assertThat(solve(s).status()).isEqualTo(INFEASIBLE);
    var other = new Row(2, 0, 2L, 1, 10, List.of(spray), false);
    assertThat(solve(input(team, row(1, 100, spray), other)).status()).isEqualTo(INFEASIBLE);
  }

  @Test
  void 전원_항공편이_없으면_전체_무게_차이를_줄인다() {
    var ground = BaggageValues.noFlight(0);
    var people = List.of(new Person(1, ground, 0, 0, 8000), new Person(2, ground, 0, 0, 9000));
    var x = new Choice(1, null, null, List.of());
    var y = new Choice(2, null, null, List.of());
    var s = input(people, row(1, 1500, x, y), row(2, 800, x, y));
    assertThat(solve(s).assignments())
        .containsExactly(new Assignment(1, 1, null), new Assignment(2, 2, null));
    var mixed = input(List.of(team.getFirst(), people.getLast()), row(1, 4000000000L, a, y));
    assertThat(solve(mixed).assignments().getFirst().memberId()).isEqualTo(2);
  }

  @Test
  void 미확인은_빼고_후보가_없으면_전체를_보류한다() {
    var unknown = new Row(2, 0, null, 1, 1, List.of(), true);
    assertThat(solve(input(team, unknown)).status()).isEqualTo(BLOCKED);
    assertThat(solve(input(team, row(1, 100, a), unknown)).assignments()).hasSize(1);
    assertThat(solve(input(team, row(1, 100, a), row(2, 10))).status()).isEqualTo(INFEASIBLE);
  }

  @Test
  void 여섯_명의_같은_무게_스무_행은_세_개나_네_개씩_나눈다() {
    var people = new java.util.ArrayList<Person>();
    var options = new Choice[6];
    for (int i = 0; i < 6; i++) {
      people.add(new Person(i, BaggageValues.noFlight(0), 0, 0, 0));
      options[i] = new Choice(i, null, null, List.of());
    }
    var rows = new Row[20];
    for (int i = 0; i < 20; i++) rows[i] = row(i, 700, options);
    var result = solve(input(people, rows));
    assertThat(result.status()).isEqualTo(OPTIMAL);
    for (var p : people)
      assertThat(result.assignments().stream().filter(a -> a.memberId() == p.id()).count())
          .isBetween(3L, 4L);
  }

  private Person fly(long id, int cabin, int checked) {
    return new Person(id, BaggageValues.flight(cabin, checked, 0), 0, 0, 0);
  }

  private Row row(long id, long weight, Choice... choices) {
    return new Row(id, 0, 1L, 1, weight, List.of(choices), false);
  }

  private Snapshot input(List<Person> people, Row... rows) {
    return new Snapshot(Route.INTERNATIONAL, List.of(), List.of(), false, people, List.of(rows));
  }
}
