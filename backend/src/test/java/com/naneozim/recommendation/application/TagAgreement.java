package com.naneozim.recommendation.application;

import com.naneozim.reference.domain.PackingTag;
import com.naneozim.trip.domain.Route;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 태그 지시문 평가(BE #318). 검토한 칸(정답)과 모델이 낸 칸을 여행지·노선·월로 맞춰 일치를 센다. 둘 다 성공한 칸만 센다. 모르는 곳(known)이 다르면 모두
 * 틀린 것으로 본다.
 */
final class TagAgreement {

  /**
   * @param cells 비교한 칸 수
   * @param exact 태그가 모두 같은 칸
   * @param destination 늘 붙는 태그(TagPrompt.DESTINATION_TAGS)가 같은 칸
   * @param month 달마다 태그(TagPrompt.MONTH_TAGS)가 같은 칸
   * @param destinations 모델 결과에서 성공한 칸이 있는 여행지 수
   * @param consistent 그중 늘 붙는 태그가 모든 달에 같은 여행지 수
   */
  record Result(
      int cells, int exact, int destination, int month, int destinations, int consistent) {

    /** 평가 문서 표의 한 줄: | 이름 | 칸 | 전체 | 늘 붙는 | 달마다 | 12개월 같은 여행지 | */
    String row(String label) {
      return "| %s | %d | %s | %s | %s | %d / %d |"
          .formatted(
              label, cells, rate(exact), rate(destination), rate(month), consistent, destinations);
    }

    private String rate(int count) {
      return "%d (%.1f%%)".formatted(count, cells == 0 ? 0.0 : count * 100.0 / cells);
    }
  }

  private record Cell(String name, Route route, int month) {}

  private TagAgreement() {}

  static Result compare(List<SeedCell> expected, List<SeedCell> actual) {
    return compare(expected, actual, TagPrompt.DESTINATION_TAGS);
  }

  static Result compareV2Tags(List<SeedCell> expected, List<SeedCell> actual) {
    var fixed = EnumSet.copyOf(TagPrompt.DESTINATION_TAGS);
    fixed.removeAll(
        EnumSet.of(
            PackingTag.URBAN_TRANSIT,
            PackingTag.COASTAL,
            PackingTag.ISLAND_HOPPING,
            PackingTag.HIGHLAND,
            PackingTag.DESERT));
    return compare(expected, actual, fixed);
  }

  private static Result compare(
      List<SeedCell> expected, List<SeedCell> actual, Set<PackingTag> fixed) {
    Map<Cell, SeedCell> answers =
        expected.stream()
            .filter(SeedCell::ok)
            .collect(Collectors.toMap(TagAgreement::cell, c -> c));
    int cells = 0;
    int exact = 0;
    int destination = 0;
    int month = 0;
    for (SeedCell got : actual) {
      SeedCell want = got.ok() ? answers.get(cell(got)) : null;
      if (want == null) {
        continue;
      }
      cells++;
      if (!Objects.equals(want.known(), got.known())) {
        continue;
      }
      boolean sameDestination = part(want, fixed).equals(part(got, fixed));
      boolean sameMonth = part(want, TagPrompt.MONTH_TAGS).equals(part(got, TagPrompt.MONTH_TAGS));
      exact += sameDestination && sameMonth ? 1 : 0;
      destination += sameDestination ? 1 : 0;
      month += sameMonth ? 1 : 0;
    }
    Map<String, Set<Set<PackingTag>>> perDestination =
        actual.stream()
            .filter(SeedCell::ok)
            .collect(
                Collectors.groupingBy(
                    c -> c.name() + "/" + c.route(),
                    Collectors.mapping(c -> part(c, fixed), Collectors.toSet())));
    int consistent =
        (int) perDestination.values().stream().filter(sets -> sets.size() == 1).count();
    return new Result(cells, exact, destination, month, perDestination.size(), consistent);
  }

  private static Cell cell(SeedCell c) {
    return new Cell(c.name(), c.route(), c.month());
  }

  private static Set<PackingTag> part(SeedCell c, Set<PackingTag> group) {
    Set<PackingTag> tags = EnumSet.noneOf(PackingTag.class);
    c.tags().stream().filter(group::contains).forEach(tags::add);
    return tags;
  }
}
