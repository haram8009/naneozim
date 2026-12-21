package com.naneozim.recommendation.application;

import com.naneozim.trip.domain.Route;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 미리 만들 여행지 목록을 문서 표에서 읽는다. 목록의 원본은 문서 하나다(목록을 바꾸면 문서와 log를 함께 고친다). */
final class SeedDestinations {

  /** Gradle 테스트는 backend/에서 돈다. */
  static final Path DOCUMENT = Path.of("..", "docs", "plan", "ai-destinations.md");

  private SeedDestinations() {}

  /**
   * '| # | 이름(키) | 노선 | 한글 별칭 | 영문 | 비고 |' 표의 줄을 읽는다. 별칭은 쉼표로 나누고 목적지 키로 정규화한다. 같은 노선에서 키가 겹치면 어느
   * 여행지인지 정할 수 없어 멈춘다.
   */
  static List<SeedDestination> parse(String markdown) {
    List<SeedDestination> destinations = new ArrayList<>();
    Map<String, String> owners = new HashMap<>();
    for (String line : markdown.lines().toList()) {
      String[] cells = line.strip().split("\\|", -1);
      // 앞뒤 '|' 때문에 칸은 8개이고, 첫 칸이 번호인 줄만 여행지다
      if (cells.length != 8 || !cells[1].strip().matches("\\d+")) {
        continue;
      }
      String name = cells[2].strip();
      Route route = route(cells[3].strip());
      Set<String> keys = new LinkedHashSet<>();
      keys.add(DestinationTags.key(name));
      aliases(cells[4]).forEach(keys::add);
      aliases(cells[5]).forEach(keys::add);
      for (String key : keys) {
        String owner = owners.putIfAbsent(route + "/" + key, name);
        if (owner != null) {
          throw new IllegalStateException("별칭 키 '%s'가 %s와 %s에 함께 있다".formatted(key, owner, name));
        }
      }
      destinations.add(new SeedDestination(name, route, List.copyOf(keys)));
    }
    return destinations;
  }

  /** 쉼표로 나눈 대표 이름의 여행지만 고른다. 비었으면 모두다. 목록에 없는 이름(오타, 별칭)이 있으면 아무것도 부르지 않고 통과하지 않게 멈춘다. */
  static List<SeedDestination> select(List<SeedDestination> destinations, String names) {
    if (names == null || names.isBlank()) {
      return destinations;
    }
    List<String> wanted = Arrays.stream(names.split(",")).map(String::strip).toList();
    List<String> unknown =
        wanted.stream()
            .filter(name -> destinations.stream().noneMatch(d -> d.name().equals(name)))
            .toList();
    if (!unknown.isEmpty()) {
      throw new IllegalArgumentException("목록에 없는 여행지: " + unknown);
    }
    return destinations.stream().filter(d -> wanted.contains(d.name())).toList();
  }

  private static Route route(String value) {
    return switch (value) {
      case "국내" -> Route.DOMESTIC;
      case "국제" -> Route.INTERNATIONAL;
      default -> throw new IllegalStateException("노선을 모른다: " + value);
    };
  }

  private static List<String> aliases(String cell) {
    return Arrays.stream(cell.split(","))
        .map(DestinationTags::key)
        .filter(key -> !key.isEmpty())
        .toList();
  }
}
