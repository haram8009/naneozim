package com.naneozim.carriage.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.carriage.application.CarriageRules.Rule;
import com.naneozim.item.domain.ItemLocation;
import com.naneozim.support.IntegrationTest;
import com.naneozim.trip.domain.Route;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

// 반입 규칙과 판정 (data-model 반입 검사 판정, S10, SP3). V9의 10개 품목으로 판정한다
@IntegrationTest
class CarriageRulesTest {

  @Autowired CarriageRules rules;
  @Autowired JdbcTemplate jdbc;

  @Test
  @DisplayName("NT26 보조배터리 위탁, 보조배터리 3개, 기내 공구는 규칙대로, 샴푸는 국내·국제 모두 기내 확인 필요")
  void 예시_짐을_규칙대로_판정한다() {
    Map<ItemLocation, Verdict> battery = judge("보조배터리", Route.INTERNATIONAL, 1);
    assertThat(battery.get(ItemLocation.CHECKED).result()).isEqualTo(CarriageResult.FORBIDDEN);
    assertThat(battery.get(ItemLocation.CABIN).result()).isEqualTo(CarriageResult.LIMITED);
    assertThat(battery.get(ItemLocation.CABIN).sourceUrl()).startsWith("https://");
    assertThat(judge("보조배터리", Route.INTERNATIONAL, 3).get(ItemLocation.CABIN).result())
        .isEqualTo(CarriageResult.FORBIDDEN);
    Verdict tool = judge("공구", Route.INTERNATIONAL, 1).get(ItemLocation.CABIN);
    assertThat(tool.result()).isEqualTo(CarriageResult.LIMITED);
    assertThat(tool.note()).isEqualTo("총길이 10cm 이하만");
    for (Route route : Route.values()) {
      Map<ItemLocation, Verdict> shampoo = judge("샴푸", route, 1);
      assertThat(shampoo.get(ItemLocation.CABIN).result()).isEqualTo(CarriageResult.NEEDS_REVIEW);
      assertThat(shampoo.get(ItemLocation.CHECKED).result()).isEqualTo(CarriageResult.ALLOWED);
    }
  }

  @Test
  @DisplayName("NT28 품목과 맞지 않는 짐은 확인 필요, 품목에 규칙이 없으면 검사 불필요")
  void 규칙에_없는_짐은_통과로_보지_않는다() {
    assertThat(CarriageRules.judge(null, null, 1).values())
        .allMatch(v -> v.result() == CarriageResult.NEEDS_REVIEW);
    assertThat(judge("상의", Route.INTERNATIONAL, 1).values())
        .allMatch(v -> v.result() == CarriageResult.NOT_REQUIRED);
  }

  @Test
  @DisplayName("NT79 규칙이 있는 모든 품목의 ALLOWED·LIMITED·FORBIDDEN 판정에 출처와 기준일이 있다")
  void 규칙_판정에는_출처와_기준일이_있다() {
    List<Long> ids =
        jdbc.queryForList("select distinct catalog_item_id from carriage_rule", Long.class);
    assertThat(ids).hasSizeGreaterThanOrEqualTo(10);
    for (Route route : Route.values()) {
      Map<Long, Map<ItemLocation, Rule>> found = rules.forCatalogItems(ids, route);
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
    assertThat(verdict(item, Route.INTERNATIONAL)).isEqualTo(CarriageResult.ALLOWED);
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
            LocalDate.of(2026, 12, 1));
    Rule volume =
        new Rule(
            ItemLocation.CHECKED,
            CarriageResult.ALLOWED,
            null,
            true,
            "용량",
            "https://example.com/volume",
            LocalDate.of(2026, 12, 2));
    var rules = Map.of(limit.location(), limit, volume.location(), volume);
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
