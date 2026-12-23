package com.naneozim.carriage.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.carriage.application.Verdict.CarriageReason;
import com.naneozim.item.domain.ItemLocation;
import com.naneozim.support.IntegrationTest;
import com.naneozim.trip.domain.Route;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

// 마이그레이션이 넣은 검토 데이터 그대로의 판정 (R07, ai-carriage-sources.md)
@IntegrationTest
class CarriageReviewDataTest {

  @Autowired CarriageRules rules;
  @Autowired JdbcTemplate jdbc;

  @Test
  void 사전의_모든_품목을_두_노선에서_검토했다() {
    assertThat(
            jdbc.queryForList(
                """
                select c.name || ' ' || v.route from carriage_review v
                join catalog_item c on c.id = v.catalog_item_id where v.status = 'UNREVIEWED'
                """,
                String.class))
        .isEmpty();
  }

  @Test
  void 규칙을_적용한_노선에는_세_위치의_규칙이_있고_제외한_노선에는_규칙이_없다() {
    assertThat(
            jdbc.queryForList(
                """
                select c.name || ' ' || v.route || ' ' || v.status
                from carriage_review v
                join catalog_item c on c.id = v.catalog_item_id
                left join carriage_rule r
                  on r.catalog_item_id = c.id and (r.route is null or r.route = v.route)
                group by c.name, v.route, v.status
                having count(distinct r.location) <> case when v.status = 'RULED' then 3 else 0 end
                """,
                String.class))
        .isEmpty();
  }

  @ParameterizedTest
  @CsvSource({
    // 품목, 노선, 기내, 위탁, 몸에 지님
    "상의, INTERNATIONAL, NOT_REQUIRED, NOT_REQUIRED, NOT_REQUIRED",
    "수영모, INTERNATIONAL, NOT_REQUIRED, NOT_REQUIRED, NOT_REQUIRED",
    "수영모, DOMESTIC, NOT_REQUIRED, NOT_REQUIRED, NOT_REQUIRED",
    "이어폰, INTERNATIONAL, NOT_REQUIRED, NOT_REQUIRED, NOT_REQUIRED",
    "노트북, INTERNATIONAL, NOT_REQUIRED, NOT_REQUIRED, NOT_REQUIRED",
    "상비약, INTERNATIONAL, NOT_REQUIRED, NOT_REQUIRED, NOT_REQUIRED",
    "샴푸, INTERNATIONAL, NEEDS_REVIEW, ALLOWED, NEEDS_REVIEW",
    "샴푸, DOMESTIC, NOT_REQUIRED, NOT_REQUIRED, NOT_REQUIRED",
    "선크림, DOMESTIC, ALLOWED, ALLOWED, ALLOWED",
    "데오드란트, DOMESTIC, ALLOWED, ALLOWED, ALLOWED",
    "세면도구, INTERNATIONAL, NEEDS_REVIEW, ALLOWED, NEEDS_REVIEW",
    "세면도구, DOMESTIC, NOT_REQUIRED, NOT_REQUIRED, NOT_REQUIRED",
    "생수, INTERNATIONAL, NEEDS_REVIEW, ALLOWED, NEEDS_REVIEW",
    "컵라면, INTERNATIONAL, LIMITED, ALLOWED, LIMITED",
    "컵라면, DOMESTIC, NOT_REQUIRED, NOT_REQUIRED, NOT_REQUIRED",
    "손소독제, INTERNATIONAL, NEEDS_REVIEW, NEEDS_REVIEW, NEEDS_REVIEW",
    "손소독제, DOMESTIC, NEEDS_REVIEW, NEEDS_REVIEW, NEEDS_REVIEW",
    "모기 기피제, DOMESTIC, NEEDS_REVIEW, NEEDS_REVIEW, NEEDS_REVIEW",
    "핫팩, DOMESTIC, NEEDS_REVIEW, NEEDS_REVIEW, NEEDS_REVIEW",
    "고데기, DOMESTIC, NEEDS_REVIEW, NEEDS_REVIEW, NEEDS_REVIEW",
    "휴대용 버너, INTERNATIONAL, NEEDS_REVIEW, NEEDS_REVIEW, NEEDS_REVIEW",
    "보조배터리, DOMESTIC, NEEDS_REVIEW, FORBIDDEN, NEEDS_REVIEW",
    "전자담배, INTERNATIONAL, LIMITED, FORBIDDEN, LIMITED",
    "라이터, INTERNATIONAL, LIMITED, FORBIDDEN, LIMITED",
    "부탄가스, DOMESTIC, FORBIDDEN, FORBIDDEN, FORBIDDEN",
    "공구, INTERNATIONAL, NEEDS_REVIEW, ALLOWED, NEEDS_REVIEW",
    "가위, INTERNATIONAL, NEEDS_REVIEW, ALLOWED, NEEDS_REVIEW",
    "칼, DOMESTIC, FORBIDDEN, ALLOWED, FORBIDDEN"
  })
  void 검토한_대로_판정한다(
      String name, Route route, CarriageResult cabin, CarriageResult checked, CarriageResult body) {
    Map<ItemLocation, Verdict> verdicts = judge(name, route);
    assertThat(verdicts.get(ItemLocation.CABIN).result()).isEqualTo(cabin);
    assertThat(verdicts.get(ItemLocation.CHECKED).result()).isEqualTo(checked);
    assertThat(verdicts.get(ItemLocation.ON_BODY).result()).isEqualTo(body);
  }

  @ParameterizedTest
  @ValueSource(strings = {"고데기", "휴대용 버너", "모기 기피제", "핫팩"})
  void 종류를_직접_봐야_하는_품목은_문구와_출처를_준다(String name) {
    assertThat(judge(name, Route.DOMESTIC).get(ItemLocation.CHECKED).reasons())
        .singleElement()
        .satisfies(
            r -> {
              assertThat(r.code()).isEqualTo(Verdict.CarriageReasonCode.OUT_OF_SCOPE);
              assertThat(r.note()).isNotBlank();
              assertThat(r.sourceUrl()).startsWith("https://");
            });
  }

  @Test
  void 손소독제는_국제선_기내만_용기_100ml까지다() {
    assertThat(note("손소독제", Route.INTERNATIONAL, ItemLocation.CABIN)).contains("100ml", "500ml");
    assertThat(note("손소독제", Route.INTERNATIONAL, ItemLocation.CHECKED)).doesNotContain("100ml");
    assertThat(note("손소독제", Route.DOMESTIC, ItemLocation.CABIN)).doesNotContain("100ml");
  }

  @Test
  void 공구는_드라이버_날_길이도_알린다() {
    assertThat(judge("공구", Route.DOMESTIC).get(ItemLocation.CABIN).note()).contains("10cm", "6cm");
  }

  @ParameterizedTest
  @EnumSource(Route.class)
  @DisplayName("NT79 규칙에서 온 판정과 사유에는 https 출처와 기준일이 있다")
  void 규칙에는_출처와_기준일이_있다(Route route) {
    for (String name :
        jdbc.queryForList(
            """
            select c.name from carriage_review v join catalog_item c on c.id = v.catalog_item_id
            where v.status = 'RULED' and v.route = ?
            """,
            String.class,
            route.name())) {
      for (Verdict verdict : judge(name, route).values()) {
        assertThat(verdict.sourceUrl()).as(name).startsWith("https://");
        assertThat(verdict.effectiveDate()).as(name).isNotNull();
        assertThat(verdict.reasons()).as(name).allMatch(r -> r.sourceUrl() != null);
      }
    }
  }

  private String note(String name, Route route, ItemLocation location) {
    List<CarriageReason> reasons = judge(name, route).get(location).reasons();
    assertThat(reasons)
        .extracting(CarriageReason::code)
        .containsExactly(
            Verdict.CarriageReasonCode.CONDITION_REQUIRED, Verdict.CarriageReasonCode.OUT_OF_SCOPE);
    return reasons.getFirst().note();
  }

  private Map<ItemLocation, Verdict> judge(String name, Route route) {
    long id = jdbc.queryForObject("select id from catalog_item where name = ?", Long.class, name);
    return CarriageRules.judge(id, rules.forCatalogItems(List.of(id), route).get(id), 1);
  }
}
