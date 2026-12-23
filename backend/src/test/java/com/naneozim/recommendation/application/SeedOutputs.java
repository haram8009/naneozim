package com.naneozim.recommendation.application;

import com.naneozim.reference.domain.PackingTag;
import com.naneozim.trip.domain.Route;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * 미리 만들기(T07)의 출력. 칸별 결과 JSON(다시 돌릴 때 읽는 원본), 사람이 여행지마다 12개월을 훑어 볼 검토 표(T08), SEEDED 적재 SQL. 표와
 * SQL은 JSON에서 만든다.
 */
final class SeedOutputs {

  /**
   * 마지막 실행의 요약.
   *
   * @param calls 이번 실행에서 부른 수
   * @param failures 이번 실행에서 실패한 수
   */
  record Summary(String model, LocalDate generatedOn, int calls, int failures, Duration elapsed) {}

  private static final JsonMapper JSON = JsonMapper.builder().build();

  // 설계 7장 태그: 날씨 6, 환경 10, 활동 8. PackingTag는 이 순서로 정의되어 있다
  private static final int WEATHER_END = PackingTag.DRY.ordinal();
  private static final int ENVIRONMENT_END = PackingTag.DESERT.ordinal();

  private SeedOutputs() {}

  /** 한 줄에 한 칸. 다시 만들 때 바뀐 칸만 diff에 보인다. */
  static String json(List<SeedCell> cells) {
    return cells.stream()
        .map(JSON::writeValueAsString)
        .collect(Collectors.joining(",\n", "[\n", "\n]\n"));
  }

  static List<SeedCell> readJson(String json) {
    return JSON.readValue(json, new TypeReference<List<SeedCell>>() {});
  }

  /** 여행지 대표 이름별 검토일(T08, `{"제주": "2026-12-21"}`). */
  static Map<String, LocalDate> readReviews(String json) {
    return JSON.readValue(json, new TypeReference<Map<String, LocalDate>>() {});
  }

  /**
   * 검토한 여행지의 성공한 칸을 별칭 키마다 SEEDED 행으로 넣는다. 이미 있는 행(실시간으로 만든 GENERATED 포함)은 덮는다. reviewed_at은 그 여행지의
   * 검토일이다. 검토일이 없는 여행지와 실패했거나 만들지 않은 칸은 넣지 않고 주석에 적는다.
   */
  static String sql(
      List<SeedDestination> destinations, List<SeedCell> cells, Map<String, LocalDate> reviews) {
    StringBuilder sql = new StringBuilder();
    sql.append(
        "-- 미리 만든 여행지 태그(AI 짐 추천 작업표 T07). DestinationSeedRun이 destination-tags.json에서 만들었다."
            + " 고칠 때는 JSON을 고치고 다시 만든다\n");
    sql.append("-- 목록: docs/plan/ai-destinations.md, 검토 표: docs/plan/ai-destination-tags.md\n");
    sql.append(
        "-- 별칭 키마다 한 행이고, 같은 키의 행이 있으면 SEEDED로 덮는다. reviewed_at은 destination-reviews.json의 검토일이다\n");
    StringBuilder rows = new StringBuilder();
    for (SeedDestination destination : destinations) {
      LocalDate reviewedAt = reviews.get(destination.name());
      if (reviewedAt == null) {
        sql.append("-- 검토 전이라 넣지 않음: ").append(destination.name()).append('\n');
        continue;
      }
      rows.append("    -- ")
          .append(destination.name())
          .append(" · ")
          .append(routeName(destination.route()))
          .append('\n');
      for (int month = 1; month <= 12; month++) {
        Optional<SeedCell> cell = find(cells, destination, month);
        if (cell.isEmpty() || !cell.get().ok()) {
          sql.append("-- 빠진 칸: ")
              .append(destination.name())
              .append(' ')
              .append(month)
              .append("월(")
              .append(cell.map(c -> c.failure().name()).orElse("만들지 않음"))
              .append(")\n");
          continue;
        }
        for (String key : destination.keys()) {
          rows.append(
              "    (%s, '%s', %d, %d, %s, '%s', 'SEEDED', DATE '%s', now()),\n"
                  .formatted(
                      quote(key),
                      destination.route().name(),
                      month,
                      TagPrompt.TAG_VERSION,
                      cell.get().known() ? "TRUE" : "FALSE",
                      sorted(cell.get().tags()).stream()
                          .map(Enum::name)
                          .collect(Collectors.joining(",", "{", "}")),
                      reviewedAt));
        }
      }
    }
    int lastComma = rows.lastIndexOf(",\n");
    if (lastComma < 0) {
      return sql.toString();
    }
    rows.deleteCharAt(lastComma);
    sql.append("INSERT INTO destination_profile")
        .append(" (destination_key, route, start_month, tag_version, known, tags, source,")
        .append(" reviewed_at, created_at)\nVALUES\n")
        .append(rows)
        .append("ON CONFLICT ON CONSTRAINT destination_profile_pk DO UPDATE\n")
        .append("    SET known = EXCLUDED.known, tags = EXCLUDED.tags, source = EXCLUDED.source,\n")
        .append("        reviewed_at = EXCLUDED.reviewed_at, created_at = EXCLUDED.created_at;\n");
    return sql.toString();
  }

  /** 여행지마다 12개월 표. 태그는 날씨·환경·활동 칸으로 나눠 정의 순서로 적는다. */
  static String reviewTable(
      List<SeedDestination> destinations,
      List<SeedCell> cells,
      Map<String, LocalDate> reviews,
      Summary summary) {
    long ok = cells.stream().filter(SeedCell::ok).count();
    StringBuilder md = new StringBuilder();
    md.append("# 미리 만든 여행지 태그 (검토용)\n\n");
    md.append("AI·T 작업표 [T07](ai-packing-wbs.md) 산출물 · 여행지: [미리 만들 여행지](ai-destinations.md)")
        .append(" · 태그 기준: [설계 7장](ai-packing.md#7-여행지-맞춤-초기-짐-추천)")
        .append(
            " · 검토: 작업표 T08 · 적재 마이그레이션: [%s](../../backend/%s)\n\n"
                .formatted(
                    DestinationSeedRun.SQL.getFileName(),
                    DestinationSeedRun.SQL.toString().replace('\\', '/')));
    md.append(
            "버전 2의 검토 결과에 지역 태그를 추가했다. 모델과 검토일은 기존 데이터 기준이며 지역 태그는 모델 호출 없이 분류했다. 이 문서와 SQL은 `backend/seed/destination-tags.json`에서 만든다. 태그를 고칠 때는 JSON의 그 칸을 고치고 다시 만든다.")
        .append(" 만드는 법은 [backend/seed/README.md](../../backend/seed/README.md).\n\n");
    md.append("| 항목 | 값 |\n|---|---|\n");
    md.append("| 모델 | ").append(summary.model()).append(" |\n");
    md.append("| 만든 날 | ").append(summary.generatedOn()).append(" |\n");
    md.append("| 태그 버전 | ").append(TagPrompt.TAG_VERSION).append(" |\n");
    md.append("| 성공한 칸 | ")
        .append(ok)
        .append(" / ")
        .append(destinations.size() * 12L)
        .append(" |\n");
    md.append("| 이번 실행 | 호출 ")
        .append(summary.calls())
        .append("번, 실패 ")
        .append(summary.failures())
        .append("번, ")
        .append(duration(summary.elapsed()))
        .append(" |\n\n");
    md.append("빈 칸은 그 갈래에 고른 태그가 없다는 뜻이다. '모르는 곳'은 known=false, '실패'와 '만들지 않음'은 SQL에 넣지 않은 칸이다.\n");
    for (int i = 0; i < destinations.size(); i++) {
      SeedDestination destination = destinations.get(i);
      md.append("\n## ")
          .append(i + 1)
          .append(". ")
          .append(destination.name())
          .append(" · ")
          .append(routeName(destination.route()))
          .append("\n\n");
      md.append("별칭 키: ").append(String.join(", ", destination.keys())).append("\n\n");
      LocalDate reviewedAt = reviews.get(destination.name());
      md.append("검토일: ")
          .append(reviewedAt == null ? "아직 검토하지 않음(적재하지 않는다)" : reviewedAt.toString())
          .append("\n\n");
      md.append("| 월 | 날씨 | 환경 | 활동 |\n|---:|---|---|---|\n");
      for (int month = 1; month <= 12; month++) {
        Optional<SeedCell> cell = find(cells, destination, month);
        String m = String.valueOf(month);
        if (cell.isEmpty()) {
          md.append(row(m, "만들지 않음", "", ""));
        } else if (!cell.get().ok()) {
          md.append(row(m, "실패(" + cell.get().failure() + ")", "", ""));
        } else if (!cell.get().known()) {
          md.append(row(m, "모르는 곳", "", ""));
        } else {
          List<PackingTag> tags = sorted(cell.get().tags());
          md.append(
              row(
                  m,
                  join(tags, 0, WEATHER_END),
                  join(tags, WEATHER_END + 1, ENVIRONMENT_END),
                  join(tags, ENVIRONMENT_END + 1, Integer.MAX_VALUE)));
        }
      }
    }
    return md.toString();
  }

  /** 빈 칸은 '| |'로 쓴다. */
  private static String row(String... cells) {
    StringBuilder row = new StringBuilder("|");
    for (String cell : cells) {
      row.append(cell.isEmpty() ? " |" : " " + cell + " |");
    }
    return row.append('\n').toString();
  }

  private static String join(List<PackingTag> tags, int from, int to) {
    return tags.stream()
        .filter(t -> t.ordinal() >= from && t.ordinal() <= to)
        .map(Enum::name)
        .collect(Collectors.joining(", "));
  }

  private static List<PackingTag> sorted(List<PackingTag> tags) {
    return tags.stream().sorted().toList();
  }

  private static Optional<SeedCell> find(
      List<SeedCell> cells, SeedDestination destination, int month) {
    return cells.stream().filter(c -> c.isAt(destination, month)).findFirst();
  }

  private static String routeName(Route route) {
    return route == Route.DOMESTIC ? "국내" : "국제";
  }

  private static String quote(String value) {
    return "'" + value.replace("'", "''") + "'";
  }

  private static String duration(Duration elapsed) {
    long minutes = elapsed.toMinutes();
    int seconds = elapsed.toSecondsPart();
    return minutes == 0 ? seconds + "초" : minutes + "분 " + seconds + "초";
  }
}
