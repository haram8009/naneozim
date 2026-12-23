package com.naneozim.recommendation.application;

import static com.naneozim.reference.domain.PackingTag.DRIVE;
import static com.naneozim.reference.domain.PackingTag.HOT;
import static com.naneozim.reference.domain.PackingTag.RAINY;
import static com.naneozim.reference.domain.PackingTag.SHOPPING;
import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.recommendation.infra.ModelFailure;
import com.naneozim.reference.domain.PackingTag;
import com.naneozim.trip.domain.Route;
import java.util.List;
import org.junit.jupiter.api.Test;

class TagAgreementTest {

  static final Route I = Route.INTERNATIONAL;

  @Test
  void 지역_태그_누락은_기존_태그끼리_비교할_때만_제외한다() {
    var expected = List.of(SeedCell.found("가", I, 1, true, List.of(HOT, PackingTag.COASTAL)));
    var actual = List.of(SeedCell.found("가", I, 1, true, List.of(HOT)));
    assertThat(TagAgreement.compareV2Tags(expected, actual).exact()).isEqualTo(1);
    assertThat(TagAgreement.compare(expected, actual).exact()).isZero();
  }

  @Test
  void 칸마다_전체와_늘_붙는_태그와_달마다_태그의_일치를_따로_센다() {
    List<SeedCell> expected =
        List.of(
            SeedCell.found("가", I, 1, true, List.of(HOT, DRIVE)),
            SeedCell.found("가", I, 2, true, List.of(RAINY, DRIVE)),
            SeedCell.found("가", I, 3, true, List.of(HOT, DRIVE)),
            SeedCell.found("가", I, 4, true, List.of(DRIVE)));
    List<SeedCell> actual =
        List.of(
            // 순서가 달라도 같다
            SeedCell.found("가", I, 1, true, List.of(DRIVE, HOT)),
            // 달마다만 틀림
            SeedCell.found("가", I, 2, true, List.of(HOT, DRIVE)),
            // 늘 붙는 것만 틀림
            SeedCell.found("가", I, 3, true, List.of(HOT, SHOPPING)),
            // 모르는 곳이면 모두 틀림
            SeedCell.found("가", I, 4, false, List.of()));

    TagAgreement.Result result = TagAgreement.compare(expected, actual);

    assertThat(result.cells()).isEqualTo(4);
    assertThat(result.exact()).isEqualTo(1);
    assertThat(result.destination()).isEqualTo(2);
    assertThat(result.month()).isEqualTo(2);
  }

  @Test
  void 실패했거나_한쪽에만_있는_칸은_세지_않는다() {
    List<SeedCell> expected =
        List.of(
            SeedCell.found("가", I, 1, true, List.of(HOT)),
            SeedCell.found("가", I, 2, true, List.of(HOT)));
    List<SeedCell> actual =
        List.of(
            SeedCell.failed("가", I, 1, ModelFailure.TIMEOUT),
            SeedCell.found("가", I, 2, true, List.of(HOT)),
            SeedCell.found("나", I, 2, true, List.of(HOT)));

    TagAgreement.Result result = TagAgreement.compare(expected, actual);

    assertThat(result.cells()).isEqualTo(1);
    assertThat(result.exact()).isEqualTo(1);
  }

  @Test
  void 늘_붙는_태그가_모든_달에_같은_여행지를_센다() {
    List<SeedCell> actual =
        List.of(
            SeedCell.found("가", I, 1, true, List.of(HOT, DRIVE)),
            SeedCell.found("가", I, 2, true, List.of(DRIVE)),
            SeedCell.found("나", I, 1, true, List.of(DRIVE)),
            SeedCell.found("나", I, 2, true, List.of(SHOPPING)));

    TagAgreement.Result result = TagAgreement.compare(actual, actual);

    assertThat(result.destinations()).isEqualTo(2);
    assertThat(result.consistent()).isEqualTo(1);
  }

  @Test
  void 결과를_표의_한_줄로_쓴다() {
    TagAgreement.Result result = new TagAgreement.Result(360, 90, 180, 120, 30, 12);

    assertThat(result.row("고치기 전"))
        .isEqualTo("| 고치기 전 | 360 | 90 (25.0%) | 180 (50.0%) | 120 (33.3%) | 12 / 30 |");
  }
}
