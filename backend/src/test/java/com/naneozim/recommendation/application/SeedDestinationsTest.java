package com.naneozim.recommendation.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.naneozim.trip.domain.Route;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

// 미리 만들 여행지(T07). 목록은 docs/plan/ai-destinations.md 표 하나만 원본으로 읽는다
class SeedDestinationsTest {

  @Test
  void 문서의_30곳을_노선과_별칭_키로_읽는다() throws Exception {
    List<SeedDestination> destinations =
        SeedDestinations.parse(Files.readString(SeedDestinations.DOCUMENT));

    assertThat(destinations).hasSize(30);
    assertThat(destinations.stream().filter(d -> d.route() == Route.DOMESTIC)).hasSize(5);
    assertThat(destinations.getFirst())
        .isEqualTo(
            new SeedDestination("제주", Route.DOMESTIC, List.of("제주", "제주도", "제주시", "서귀포", "jeju")));
    assertThat(find(destinations, "강릉").keys()).containsExactly("강릉", "강원도강릉", "gangneung");
    assertThat(find(destinations, "경주").keys()).containsExactly("경주", "gyeongju");
    assertThat(find(destinations, "코타키나발루").keys()).containsExactly("코타키나발루", "코타", "kotakinabalu");
    assertThat(find(destinations, "타이베이").keys())
        .containsExactly("타이베이", "타이페이", "대만", "taipei", "taiwan");
  }

  @Test
  void 별칭_키는_노선_안에서_겹치지_않고_20자를_넘지_않는다() throws Exception {
    List<SeedDestination> destinations =
        SeedDestinations.parse(Files.readString(SeedDestinations.DOCUMENT));

    Set<String> seen = new HashSet<>();
    for (SeedDestination d : destinations) {
      for (String key : d.keys()) {
        assertThat(seen.add(d.route() + key)).as(key).isTrue();
        assertThat(key.length()).as(key).isLessThanOrEqualTo(DestinationTags.MAX_KEY_LENGTH);
      }
    }
  }

  @Test
  void 같은_노선에서_별칭이_겹치면_읽지_않는다() {
    String table =
        """
        | # | 이름(키) | 노선 | 한글 별칭 | 영문 | 비고 |
        |---:|---|---|---|---|---|
        | 1 | 오사카 | 국제 | 간사이 | Osaka | |
        | 2 | 교토 | 국제 | 간 사이 | Kyoto | |
        """;

    assertThatThrownBy(() -> SeedDestinations.parse(table))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("간사이");
  }

  @Test
  void 일부만_돌릴_때_목록에_없는_이름을_주면_멈춘다() {
    List<SeedDestination> destinations =
        List.of(
            new SeedDestination("제주", Route.DOMESTIC, List.of("제주", "jeju")),
            new SeedDestination("괌", Route.INTERNATIONAL, List.of("괌", "guam")));

    assertThat(SeedDestinations.select(destinations, " 괌 "))
        .extracting(SeedDestination::name)
        .containsExactly("괌");
    assertThat(SeedDestinations.select(destinations, "")).isEqualTo(destinations);
    assertThat(SeedDestinations.select(destinations, null)).isEqualTo(destinations);
    assertThatThrownBy(() -> SeedDestinations.select(destinations, "괌,Jeju"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Jeju");
  }

  @Test
  void 문서가_가리키는_파일이_있다() {
    assertThat(Path.of("..").resolve("docs")).isDirectory();
    assertThat(SeedDestinations.DOCUMENT).exists();
  }

  private static SeedDestination find(List<SeedDestination> destinations, String name) {
    return destinations.stream().filter(d -> d.name().equals(name)).findFirst().orElseThrow();
  }
}
