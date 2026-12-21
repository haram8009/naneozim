package com.naneozim.recommendation.application;

import static com.naneozim.reference.domain.PackingTag.COLD;
import static com.naneozim.reference.domain.PackingTag.DUST;
import static com.naneozim.reference.domain.PackingTag.HIKING;
import static com.naneozim.reference.domain.PackingTag.HOT;
import static com.naneozim.reference.domain.PackingTag.WATER;
import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.recommendation.application.SeedOutputs.Summary;
import com.naneozim.recommendation.infra.ModelFailure;
import com.naneozim.trip.domain.Route;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

// 미리 만들기 스크립트(T07) 출력: 칸별 결과 JSON, 사람이 볼 검토 표, SEEDED 적재 SQL
class SeedOutputsTest {

  static final SeedDestination JEJU =
      new SeedDestination("제주", Route.DOMESTIC, List.of("제주", "제주도", "jeju"));
  static final SeedDestination GUAM =
      new SeedDestination("괌", Route.INTERNATIONAL, List.of("괌", "guam"));

  static List<SeedCell> cells() {
    List<SeedCell> cells = new ArrayList<>();
    for (int month = 1; month <= 12; month++) {
      cells.add(
          switch (month) {
            case 1 -> SeedCell.found("제주", Route.DOMESTIC, 1, true, List.of(HIKING, COLD, DUST));
            case 3 -> SeedCell.failed("제주", Route.DOMESTIC, 3, ModelFailure.TIMEOUT);
            case 4 -> SeedCell.found("제주", Route.DOMESTIC, 4, false, List.of());
            default -> SeedCell.found("제주", Route.DOMESTIC, month, true, List.of());
          });
    }
    cells.add(SeedCell.found("괌", Route.INTERNATIONAL, 7, true, List.of(WATER, HOT)));
    return cells;
  }

  @Test
  void 칸별_결과는_한_줄에_한_칸인_JSON으로_쓰고_그대로_다시_읽는다() {
    String json = SeedOutputs.json(cells());

    assertThat(json.lines()).hasSize(cells().size() + 2);
    assertThat(json.lines().skip(1).findFirst().orElseThrow())
        .isEqualTo(
            "{\"name\":\"제주\",\"route\":\"DOMESTIC\",\"month\":1,\"known\":true,"
                + "\"tags\":[\"HIKING\",\"COLD\",\"DUST\"],\"failure\":null},");
    assertThat(SeedOutputs.readJson(json)).isEqualTo(cells());
  }

  static final Map<String, LocalDate> REVIEWS = Map.of("제주", LocalDate.of(2026, 12, 21));

  @Test
  void SQL은_검토한_여행지의_성공한_칸을_별칭_키마다_검토일과_함께_SEEDED로_넣는다() {
    String sql = SeedOutputs.sql(List.of(JEJU, GUAM), cells(), REVIEWS);

    assertThat(sql)
        .contains(
            "INSERT INTO destination_profile"
                + " (destination_key, route, start_month, tag_version, known, tags, source,"
                + " reviewed_at, created_at)")
        // 태그는 정의 순서로 맞춘다
        .contains(
            "('제주', 'DOMESTIC', 1, "
                + TagPrompt.TAG_VERSION
                + ", TRUE, '{COLD,DUST,HIKING}', 'SEEDED', DATE '2026-12-21', now())")
        .contains(
            "('제주도', 'DOMESTIC', 1, "
                + TagPrompt.TAG_VERSION
                + ", TRUE, '{COLD,DUST,HIKING}', 'SEEDED', DATE '2026-12-21', now())")
        .contains(
            "('jeju', 'DOMESTIC', 1, "
                + TagPrompt.TAG_VERSION
                + ", TRUE, '{COLD,DUST,HIKING}', 'SEEDED', DATE '2026-12-21', now())")
        .contains(
            "('제주', 'DOMESTIC', 4, "
                + TagPrompt.TAG_VERSION
                + ", FALSE, '{}', 'SEEDED', DATE '2026-12-21', now())")
        .doesNotContain("'DOMESTIC', 3, ")
        .contains("-- 빠진 칸: 제주 3월(TIMEOUT)")
        // 검토일이 없는 여행지는 넣지 않는다(log 12/21 여행지 태그 검토일)
        .doesNotContain("'guam'")
        .contains("-- 검토 전이라 넣지 않음: 괌")
        .doesNotContain("NULL")
        .contains("ON CONFLICT ON CONSTRAINT destination_profile_pk DO UPDATE")
        .endsWith(";\n");
    // 제주 11칸 × 별칭 3
    assertThat(sql.lines().filter(l -> l.contains("'SEEDED'"))).hasSize(33);
  }

  @Test
  void 적재_마이그레이션은_태그_JSON과_검토일_파일로_다시_만든_것과_같다() throws IOException {
    List<SeedDestination> destinations =
        SeedDestinations.parse(Files.readString(SeedDestinations.DOCUMENT));
    String expected =
        SeedOutputs.sql(
            destinations,
            SeedOutputs.readJson(Files.readString(DestinationSeedRun.CELLS)),
            SeedOutputs.readReviews(Files.readString(DestinationSeedRun.REVIEWS)));

    // 마이그레이션은 손으로 고치지 않는다. 다르면 JSON을 고치고 DestinationSeedRun으로 다시 만든다(backend/seed/README.md)
    assertThat(Files.readString(DestinationSeedRun.SQL)).isEqualTo(expected);
  }

  @Test
  void 검토일은_여행지_이름별_날짜로_읽는다() {
    assertThat(
            SeedOutputs.readReviews("{\n  \"제주\": \"2026-12-21\",\n  \"괌\": \"2026-12-22\"\n}\n"))
        .containsExactlyInAnyOrderEntriesOf(
            Map.of("제주", LocalDate.of(2026, 12, 21), "괌", LocalDate.of(2026, 12, 22)));
  }

  @Test
  void 검토_표는_여행지마다_12개월을_날씨_환경_활동으로_나눠_보인다() {
    Summary summary =
        new Summary("gpt-test", LocalDate.of(2026, 12, 21), 13, 1, Duration.ofSeconds(75));

    String table = SeedOutputs.reviewTable(List.of(JEJU, GUAM), cells(), REVIEWS, summary);

    assertThat(table)
        .contains("| 모델 | gpt-test |")
        .contains("| 만든 날 | 2026-12-21 |")
        .contains("| 태그 버전 | " + TagPrompt.TAG_VERSION + " |")
        .contains("| 성공한 칸 | 12 / 24 |")
        .contains("| 이번 실행 | 호출 13번, 실패 1번, 1분 15초 |")
        .contains("## 1. 제주 · 국내")
        .contains("별칭 키: 제주, 제주도, jeju")
        .contains("검토일: 2026-12-21")
        .contains("검토일: 아직 검토하지 않음(적재하지 않는다)")
        .contains("| 월 | 날씨 | 환경 | 활동 |")
        .contains("| 1 | COLD | DUST | HIKING |")
        .contains("| 2 | | | |")
        .contains("| 3 | 실패(TIMEOUT) | | |")
        .contains("| 4 | 모르는 곳 | | |")
        .contains("## 2. 괌 · 국제")
        .contains("| 1 | 만들지 않음 | | |")
        .contains("| 7 | HOT | | WATER |");
  }
}
