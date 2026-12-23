package com.naneozim.carriage.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.carriage.application.CarriageRules.Rule;
import com.naneozim.item.domain.ItemLocation;
import com.naneozim.support.IntegrationTest;
import com.naneozim.support.ReviewedCarriage;
import com.naneozim.trip.domain.Route;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

// 반입 규칙과 판정 (data-model 반입 검사 판정, S10, SP3). V9의 10개 품목으로 판정한다
@IntegrationTest
class CarriageRulesTest {

  @Autowired CarriageRules rules;
  @Autowired JdbcTemplate jdbc;

  @Test
  @ReviewedCarriage
  @DisplayName("NT26 보조배터리 위탁과 수량, 기내 공구, 국제선 샴푸를 규칙대로 판정한다")
  void 예시_짐을_규칙대로_판정한다() {
    Map<ItemLocation, Verdict> battery = judge("보조배터리", Route.INTERNATIONAL, 1);
    assertThat(battery.get(ItemLocation.CHECKED).result()).isEqualTo(CarriageResult.FORBIDDEN);
    assertThat(battery.get(ItemLocation.CABIN).result()).isEqualTo(CarriageResult.LIMITED);
    assertThat(battery.get(ItemLocation.CABIN).sourceUrl()).startsWith("https://");
    assertThat(judge("보조배터리", Route.INTERNATIONAL, 3).get(ItemLocation.CABIN).result())
        .isEqualTo(CarriageResult.FORBIDDEN);
    Verdict tool = judge("공구", Route.INTERNATIONAL, 1).get(ItemLocation.CABIN);
    assertThat(tool.result()).isEqualTo(CarriageResult.LIMITED);
    assertThat(tool.note()).contains("10cm");
    var shampoo = judge("샴푸", Route.INTERNATIONAL, 1);
    assertThat(shampoo.get(ItemLocation.CABIN).result()).isEqualTo(CarriageResult.NEEDS_REVIEW);
    assertThat(shampoo.get(ItemLocation.CHECKED).result()).isEqualTo(CarriageResult.ALLOWED);
  }

  @Test
  @ReviewedCarriage
  @DisplayName("NT28 품목과 맞지 않는 짐은 확인 필요, 검토로 제외한 품목은 검사 불필요")
  void 규칙에_없는_짐은_통과로_보지_않는다() {
    assertThat(CarriageRules.judge(null, null, 1).values())
        .allMatch(v -> v.result() == CarriageResult.NEEDS_REVIEW);
    assertThat(judge("상의", Route.INTERNATIONAL, 1).values())
        .allMatch(v -> v.result() == CarriageResult.NOT_REQUIRED);
  }

  @Test
  @ReviewedCarriage
  @DisplayName("NT79 규칙이 있는 모든 품목의 ALLOWED·LIMITED·FORBIDDEN 판정에 출처와 기준일이 있다")
  void 규칙_판정에는_출처와_기준일이_있다() {
    List<Long> ids =
        jdbc.queryForList("select distinct catalog_item_id from carriage_rule", Long.class);
    assertThat(ids).hasSizeGreaterThanOrEqualTo(10);
    for (Route route : Route.values()) {
      var found = rules.forCatalogItems(ids, route);
      for (long id : ids) {
        for (long quantity : List.of(1L, 100L)) {
          assertThat(CarriageRules.judge(id, found.get(id), quantity).values())
              .filteredOn(
                  v -> Set.of("ALLOWED", "LIMITED", "FORBIDDEN").contains(v.result().name()))
              .allMatch(v -> v.sourceUrl() != null && v.effectiveDate() != null);
        }
      }
    }
  }

  @Test
  void 노선을_정한_규칙이_둘_다_규칙보다_앞선다() {
    String name = "규칙" + UUID.randomUUID().toString().substring(0, 8);
    long item =
        jdbc.queryForObject(
            "insert into catalog_item (name, default_weight_g) values (?, 10) returning id",
            Long.class,
            name);
    jdbc.update("insert into catalog_alias (alias, catalog_item_id) values (?, ?)", name, item);
    String insert =
        "insert into carriage_rule (catalog_item_id, route, location, verdict, source_url,"
            + " effective_date) values (?, ?, 'CABIN', ?, 'https://example.com', '2026-12-12')";
    jdbc.update(insert, item, null, "ALLOWED");
    jdbc.update(insert, item, "DOMESTIC", "FORBIDDEN");

    assertThat(verdict(item, Route.DOMESTIC)).isEqualTo(CarriageResult.FORBIDDEN);
    assertThat(verdict(item, Route.INTERNATIONAL)).isEqualTo(CarriageResult.NEEDS_REVIEW);
  }

  @Test
  void 수량_초과와_조건_누락이_겹치면_각각의_근거를_남긴다() {
    Rule limit =
        new Rule(
            ItemLocation.CABIN,
            CarriageResult.LIMITED,
            2,
            false,
            "수량",
            "https://example.com/count",
            LocalDate.of(2026, 12, 1),
            false);
    Rule volume =
        new Rule(
            ItemLocation.CHECKED,
            CarriageResult.ALLOWED,
            null,
            true,
            "용량",
            "https://example.com/volume",
            LocalDate.of(2026, 12, 2),
            false);
    var rules =
        new CarriageRules.RuleSet(
            CarriageRules.Status.RULED,
            false,
            true,
            Map.of(limit.location(), limit, volume.location(), volume));
    var verdicts = CarriageRules.judge(1L, rules, 3);
    Verdict checked = verdicts.get(ItemLocation.CHECKED);
    assertThat(checked.result()).isEqualTo(CarriageResult.FORBIDDEN);
    assertThat(checked.sourceUrl()).isEqualTo(limit.sourceUrl());
    assertThat(checked.reasons())
        .extracting(Verdict.CarriageReason::sourceUrl)
        .containsExactly(limit.sourceUrl(), volume.sourceUrl());
    assertThat(verdicts.get(ItemLocation.ON_BODY).reasons())
        .extracting(Verdict.CarriageReason::code)
        .containsExactly(
            Verdict.CarriageReasonCode.QUANTITY_EXCEEDED, Verdict.CarriageReasonCode.UNREVIEWED);
    assertThat(CarriageRules.judge(1L, rules, 2).get(ItemLocation.CABIN).reasons()).isEmpty();
  }

  @Test
  @Transactional
  void 검사_제외는_검토한_노선에서_재검토일까지만_유효하다() {
    LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
    review("상의", "EXEMPT", today);
    assertThat(judge("상의", Route.INTERNATIONAL, 1).values())
        .allMatch(v -> v.result() == CarriageResult.NOT_REQUIRED && v.reasons().isEmpty());
    jdbc.update(
        "delete from carriage_review where route = 'DOMESTIC' and catalog_item_id = (select id from catalog_item where name = '상의')");
    assertReview("상의", Route.DOMESTIC, "UNREVIEWED");
    review("상의", "EXEMPT", today.minusDays(1));
    assertReview("상의", Route.INTERNATIONAL, "REVIEW_OVERDUE");
    review("상의", "RULED", today);
    assertReview("상의", Route.INTERNATIONAL, "UNREVIEWED");
  }

  @Test
  @Transactional
  void 일반_규칙만_자동_허용하고_범위와_기한_경고는_금지와_함께_보인다() {
    LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
    review("샴푸", "RULED", today);
    for (String scope : List.of("UNKNOWN", "CARRIER_ONLY", "GENERAL")) {
      jdbc.update(
          "update carriage_rule set scope = ?, manual_check_required = ?",
          scope,
          scope.equals("GENERAL"));
      assertReview("샴푸", Route.INTERNATIONAL, "OUT_OF_SCOPE");
    }
    jdbc.update("update carriage_rule set manual_check_required = false");
    assertThat(judge("샴푸", Route.INTERNATIONAL, 1).get(ItemLocation.CHECKED).result())
        .isEqualTo(CarriageResult.ALLOWED);
    review("샴푸", "RULED", today.minusDays(1));
    assertReview("샴푸", Route.INTERNATIONAL, "REVIEW_OVERDUE");
    review("보조배터리", "RULED", today.minusDays(1));
    jdbc.update("update carriage_rule set scope = 'CARRIER_ONLY'");
    Verdict checked = judge("보조배터리", Route.INTERNATIONAL, 3).get(ItemLocation.CHECKED);
    assertThat(checked.result()).isEqualTo(CarriageResult.FORBIDDEN);
    assertThat(checked.reasons())
        .extracting(r -> r.code().name())
        .containsExactly("INVALID_LOCATION", "QUANTITY_EXCEEDED", "OUT_OF_SCOPE", "REVIEW_OVERDUE");
  }

  @Test
  @Transactional
  void 액체_규칙은_국제선에서만_적용하고_근거가_갈리는_손소독제는_확인을_요구한다() {
    jdbc.update("update carriage_review set review_due_at = '2099-12-31'");
    for (String name : List.of("샴푸", "선크림", "세면도구", "스킨케어")) {
      assertThat(judge(name, Route.DOMESTIC, 1).values())
          .allMatch(v -> v.result() == CarriageResult.NOT_REQUIRED && v.reasons().isEmpty());
      assertThat(judge(name, Route.INTERNATIONAL, 1).get(ItemLocation.CABIN).reasons())
          .extracting(r -> r.code().name())
          .contains("CONDITION_REQUIRED");
    }
    for (Route route : Route.values()) {
      assertThat(judge("손소독제", route, 1).values())
          .allMatch(v -> v.result() == CarriageResult.NEEDS_REVIEW);
      assertThat(judge("공구", route, 1).get(ItemLocation.CABIN).note())
          .contains("드라이버", "6cm", "10cm");
    }
  }

  private void assertReview(String name, Route route, String code) {
    Verdict verdict = judge(name, route, 1).get(ItemLocation.CHECKED);
    assertThat(verdict.result()).isEqualTo(CarriageResult.NEEDS_REVIEW);
    assertThat(verdict.reasons()).extracting(r -> r.code().name()).containsExactly(code);
  }

  private void review(String name, String status, LocalDate due) {
    assertThat(
            jdbc.update(
                """
        update carriage_review set status = ?, reviewed_at = date '2000-01-01', review_due_at = ?, evidence = 'test'
        where route = 'INTERNATIONAL' and catalog_item_id = (select id from catalog_item where name = ?)
        """,
                status,
                due,
                name))
        .isOne();
  }

  private CarriageResult verdict(long item, Route route) {
    return CarriageRules.judge(item, rules.forCatalogItems(List.of(item), route).get(item), 1)
        .get(ItemLocation.CABIN)
        .result();
  }

  private Map<ItemLocation, Verdict> judge(String name, Route route, long quantity) {
    long id = jdbc.queryForObject("select id from catalog_item where name = ?", Long.class, name);
    return CarriageRules.judge(id, rules.forCatalogItems(List.of(id), route).get(id), quantity);
  }
}
