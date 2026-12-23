package com.naneozim.recommendation.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.naneozim.carriage.application.CarriageCheck;
import com.naneozim.carriage.application.CarriageCheck.Planned;
import com.naneozim.member.application.Membership;
import com.naneozim.recommendation.application.ItemAnalyses.Line;
import com.naneozim.reference.application.Catalog;
import com.naneozim.reference.application.CatalogMatch;
import com.naneozim.reference.domain.CatalogNames;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ItemAnalysesTest {

  @ParameterizedTest
  @ValueSource(strings = {"기타", "배터리 케이스 2개", "배터리 충전기 65W"})
  void 단독_배터리와_주의_품목만_수량과_수정_대상을_유지해_검사한다(String other) {
    Catalog catalog = mock(Catalog.class);
    ItemEstimates estimates = mock(ItemEstimates.class);
    CarriageCheck carriage = mock(CarriageCheck.class);
    var service =
        new ItemAnalyses(
            mock(Membership.class), catalog, estimates, carriage, new SimpleMeterRegistry());
    var battery = new CatalogMatch(1, 200, true, "보조배터리");
    var lighter = new CatalogMatch(2, 20, true, "라이터");
    when(catalog.matchAll(List.of("배터리 50Wh", "불 붙이는 도구", other, "보조배터리")))
        .thenReturn(Map.of("보조배터리", battery));
    when(estimates.find(eq(2L), any(), eq(Attempt.BATCH)))
        .thenReturn(
            Map.of(
                "배터리50wh",
                ItemEstimate.of(List.of(), 180),
                "불붙이는도구",
                ItemEstimate.of(List.of(), null, 2L),
                CatalogNames.normalize(other),
                ItemEstimate.of(List.of(1L), null, other.equals("기타") ? null : 1L)));
    when(catalog.byIds(any())).thenReturn(Map.of(1L, battery, 2L, lighter));
    var planned =
        List.of(new Planned(1L, 2, 42L), new Planned(2L, 1, null), new Planned(null, 1, null));
    when(carriage.planned(1, 2, planned)).thenReturn(List.of(Map.of(), Map.of(), Map.of()));

    var rows =
        service.analyze(
            1,
            2,
            List.of(
                new Line("a", "배터리 50Wh", 2, 42L),
                new Line("b", "불 붙이는 도구", 1, null),
                new Line("c", other, 1, null)));

    assertThat(rows)
        .extracting(ItemAnalyses.Result::cautionItem)
        .containsExactly(battery, lighter, null);
    assertThat(rows.get(1).status()).isEqualTo(ItemAnalysisStatus.READY);
  }
}
