package com.naneozim.carriage.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.carriage.application.CarriageRules.Load;
import com.naneozim.carriage.application.Verdict.CarriageReason;
import com.naneozim.item.domain.ConditionValues;
import com.naneozim.item.domain.ConditionValues.ToolType;
import com.naneozim.item.domain.ItemLocation;
import com.naneozim.support.IntegrationTest;
import com.naneozim.trip.domain.Route;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

// 추가 조건의 기준과 경계값 (S25, ai-carriage-sources 7장). V27의 기준 데이터로 판정한다
@IntegrationTest
class ConditionRulesTest {

  @Autowired CarriageRules rules;
  @Autowired JdbcTemplate jdbc;

  @ParameterizedTest
  @CsvSource({
    "99.99, LIMITED, ''",
    "100, LIMITED, ''",
    "100.01, NEEDS_REVIEW, OUT_OF_SCOPE",
    "160, NEEDS_REVIEW, OUT_OF_SCOPE",
    "160.01, FORBIDDEN, CONDITION_NOT_MET"
  })
  void 보조배터리는_100Wh와_160Wh에서_나뉜다(BigDecimal wh, CarriageResult result, String codes) {
    var verdicts = judge("보조배터리", Route.INTERNATIONAL, battery(wh, null, null));
    assertVerdict(verdicts.get(ItemLocation.CABIN), result, codes);
    assertVerdict(verdicts.get(ItemLocation.ON_BODY), result, codes);
    assertVerdict(verdicts.get(ItemLocation.CHECKED), CarriageResult.FORBIDDEN, "INVALID_LOCATION");
  }

  @ParameterizedTest
  @CsvSource({
    "10000, 3.7, LIMITED, ''",
    "27027, 3.7, LIMITED, ''",
    "27028, 3.7, NEEDS_REVIEW, OUT_OF_SCOPE",
    "43244, 3.7, FORBIDDEN, CONDITION_NOT_MET"
  })
  void 용량은_mAh와_전압으로도_계산한다(BigDecimal mah, BigDecimal volt, CarriageResult result, String codes) {
    assertVerdict(
        judge("보조배터리", Route.DOMESTIC, battery(null, mah, volt)).get(ItemLocation.CABIN),
        result,
        codes);
  }

  @Test
  void 전압을_모르면_추측하지_않고_적힌_Wh가_있으면_그_값을_쓴다() {
    BigDecimal mah = new BigDecimal("50000");
    assertVerdict(
        judge("보조배터리", Route.INTERNATIONAL, battery(null, mah, null)).get(ItemLocation.CABIN),
        CarriageResult.NEEDS_REVIEW,
        "CONDITION_REQUIRED");
    assertVerdict(
        judge(
                "보조배터리",
                Route.INTERNATIONAL,
                battery(new BigDecimal("37"), mah, new BigDecimal("3.7")))
            .get(ItemLocation.CABIN),
        CarriageResult.LIMITED,
        "");
  }

  @ParameterizedTest
  @CsvSource({
    "샴푸, 100, LIMITED_OR_ALLOWED, ''",
    "샴푸, 101, FORBIDDEN, CONDITION_NOT_MET",
    "생수, 500, FORBIDDEN, CONDITION_NOT_MET",
    "샴푸, , NEEDS_REVIEW, CONDITION_REQUIRED"
  })
  void 국제선_액체는_기내에서_용기마다_100ml까지다(String name, Integer ml, String result, String codes) {
    var verdicts = judge(name, Route.INTERNATIONAL, ml(ml, null));
    for (ItemLocation location : List.of(ItemLocation.CABIN, ItemLocation.ON_BODY)) {
      Verdict verdict = verdicts.get(location);
      assertThat(codes(verdict)).isEqualTo(codes);
      if (result.equals("LIMITED_OR_ALLOWED")) {
        assertThat(verdict.result()).isIn(CarriageResult.LIMITED, CarriageResult.ALLOWED);
      } else {
        assertThat(verdict.result().name()).isEqualTo(result);
      }
    }
    assertVerdict(verdicts.get(ItemLocation.CHECKED), CarriageResult.ALLOWED, "");
    assertThat(judge(name, Route.DOMESTIC, ml(ml, null)).values())
        .allMatch(v -> v.result() == CarriageResult.NOT_REQUIRED);
  }

  @Test
  void 용기가_100ml_이하면_여러_개여도_합계로_막지_않는다() {
    Load load = new Load(20, 20, ml(100, null), Map.of());
    assertThat(judge("샴푸", Route.INTERNATIONAL, load).get(ItemLocation.CABIN).reasons()).isEmpty();
  }

  @ParameterizedTest
  @CsvSource({
    "100, OUT_OF_SCOPE, OUT_OF_SCOPE",
    "101, 'CONDITION_NOT_MET,OUT_OF_SCOPE', OUT_OF_SCOPE",
    "500, 'CONDITION_NOT_MET,OUT_OF_SCOPE', OUT_OF_SCOPE",
    "501, 'CONDITION_NOT_MET,OUT_OF_SCOPE', 'CONDITION_NOT_MET,OUT_OF_SCOPE'",
    ", 'CONDITION_REQUIRED,OUT_OF_SCOPE', 'CONDITION_REQUIRED,OUT_OF_SCOPE'"
  })
  void 손소독제는_기준_안이어도_확인_필요로_남는다(Integer ml, String cabin, String checked) {
    var verdicts = judge("손소독제", Route.INTERNATIONAL, ml(ml, null));
    assertThat(codes(verdicts.get(ItemLocation.CHECKED))).isEqualTo(checked);
    // 501ml면 합계 500ml도 넘는다
    assertThat(codes(verdicts.get(ItemLocation.CABIN)).replace("QUANTITY_EXCEEDED,", ""))
        .isEqualTo(cabin);
    assertThat(codes(judge("손소독제", Route.DOMESTIC, ml(ml, null)).get(ItemLocation.CABIN)))
        .isEqualTo(checked);
  }

  @ParameterizedTest
  @CsvSource({"400, ''", "401, QUANTITY_EXCEEDED"})
  void 국제선_기내_손소독제는_합계_500ml까지다(long others, String codes) {
    Load load = new Load(2, 1, ml(100, null), Map.of("SANITIZER_CABIN", others));
    Verdict cabin = judge("손소독제", Route.INTERNATIONAL, load).get(ItemLocation.CABIN);
    assertThat(codes(cabin)).isEqualTo(codes.isEmpty() ? "OUT_OF_SCOPE" : codes + ",OUT_OF_SCOPE");
    if (!codes.isEmpty()) {
      CarriageReason reason = cabin.reasons().getFirst();
      assertThat(reason.totalMl()).isEqualTo(501);
      assertThat(reason.maxMl()).isEqualTo(500);
      assertThat(reason.totalQuantity()).isNull();
      assertThat(reason.maxQuantity()).isNull();
    }
    assertThat(codes(judge("손소독제", Route.INTERNATIONAL, load).get(ItemLocation.CHECKED)))
        .isEqualTo("OUT_OF_SCOPE");
  }

  @ParameterizedTest
  @CsvSource({
    "true, 500, 4, ''",
    "true, 501, 1, CONDITION_NOT_MET",
    "true, 500, 5, QUANTITY_EXCEEDED",
    "true, 501, 4, 'CONDITION_NOT_MET,QUANTITY_EXCEEDED'",
    "true, , 1, CONDITION_REQUIRED",
    "false, 501, 5, ''",
    ", 501, 5, ''"
  })
  void 스프레이만_위탁에서_500ml와_합계_2L를_본다(Boolean aerosol, Integer ml, int quantity, String codes) {
    for (String name : List.of("선크림", "데오드란트")) {
      Load load = new Load(quantity, quantity, ml(ml, aerosol), Map.of());
      assertThat(codes(judge(name, Route.INTERNATIONAL, load).get(ItemLocation.CHECKED)))
          .isEqualTo(codes);
    }
  }

  // #657: 국내선은 액체류 제한이 없지만 스프레이에는 세 위치 모두 같은 한도가 있다
  @ParameterizedTest
  @CsvSource({
    "true, 500, 4, 0, ALLOWED, ''",
    "true, 501, 1, 0, FORBIDDEN, CONDITION_NOT_MET",
    "true, 500, 5, 0, FORBIDDEN, QUANTITY_EXCEEDED",
    "true, 500, 1, 1500, ALLOWED, ''",
    "true, 500, 1, 1501, FORBIDDEN, QUANTITY_EXCEEDED",
    "true, , 1, 0, NEEDS_REVIEW, CONDITION_REQUIRED",
    "false, 750, 9, 0, ALLOWED, ''",
    ", 750, 9, 0, ALLOWED, ''",
    ", , 9, 0, ALLOWED, ''"
  })
  void 국내선_스프레이는_세_위치_모두_500ml와_합계_2L까지다(
      Boolean aerosol, Integer ml, int quantity, long others, CarriageResult result, String codes) {
    for (String name : List.of("선크림", "데오드란트")) {
      Load load = new Load(quantity, quantity, ml(ml, aerosol), Map.of("AEROSOL", others));
      var verdicts = judge(name, Route.DOMESTIC, load);
      assertThat(verdicts).hasSize(3);
      verdicts.values().forEach(verdict -> assertVerdict(verdict, result, codes));
    }
  }

  @ParameterizedTest
  @CsvSource({
    "6, LIMITED, ''",
    "6.01, FORBIDDEN, CONDITION_NOT_MET",
    ", NEEDS_REVIEW, CONDITION_REQUIRED"
  })
  void 가위는_날_6cm까지다(BigDecimal blade, CarriageResult result, String codes) {
    var verdicts = judge("가위", Route.DOMESTIC, tool(blade, null, null));
    assertVerdict(verdicts.get(ItemLocation.CABIN), result, codes);
    assertThat(verdicts.get(ItemLocation.CHECKED).result()).isEqualTo(CarriageResult.ALLOWED);
  }

  @ParameterizedTest
  @CsvSource({
    "DRIVER, 6, , LIMITED, ''",
    "DRIVER, 6.1, , FORBIDDEN, CONDITION_NOT_MET",
    "DRIVER, , 30, NEEDS_REVIEW, CONDITION_REQUIRED",
    "OTHER, , 10, LIMITED, ''",
    "OTHER, , 10.1, FORBIDDEN, CONDITION_NOT_MET",
    "OTHER, 5, , NEEDS_REVIEW, CONDITION_REQUIRED",
    ", 5, 5, NEEDS_REVIEW, CONDITION_REQUIRED"
  })
  void 드라이버는_날_길이로_다른_공구는_총길이로_본다(
      ToolType type, BigDecimal blade, BigDecimal length, CarriageResult result, String codes) {
    assertVerdict(
        judge("공구", Route.INTERNATIONAL, tool(blade, type, length)).get(ItemLocation.CABIN),
        result,
        codes);
  }

  @Test
  void 수량과_조건이_함께_벗어나면_둘_다_남긴다() {
    Load load = new Load(3, 3, battery(new BigDecimal("200"), null, null), Map.of());
    var verdicts = judge("보조배터리", Route.INTERNATIONAL, load);
    assertThat(codes(verdicts.get(ItemLocation.CABIN)))
        .isEqualTo("CONDITION_NOT_MET,QUANTITY_EXCEEDED");
    assertThat(codes(verdicts.get(ItemLocation.CHECKED)))
        .isEqualTo("INVALID_LOCATION,QUANTITY_EXCEEDED");
  }

  @ParameterizedTest
  @CsvSource({
    "부탄가스, , true",
    "보조배터리, , false",
    "보조배터리, 100.01, false",
    "보조배터리, 160, false",
    "보조배터리, 160.01, true",
    "고데기, , false",
    "칼, , false",
    "상의, , false"
  })
  void 전면_금지는_수량과_관계없이_확실한_금지만_센다(String name, BigDecimal wh, boolean prohibited) {
    long id = id(name);
    assertThat(
            CarriageRules.prohibited(
                rules.forCatalogItems(List.of(id), Route.INTERNATIONAL).get(id),
                wh == null ? null : battery(wh, null, null)))
        .isEqualTo(prohibited);
  }

  @Test
  void 모든_기준에_출처와_기준일이_있고_용량을_묻는_규칙에는_기준이_있다() {
    assertThat(
            jdbc.queryForList(
                """
                select c.name from carriage_rule r join catalog_item c on c.id = r.catalog_item_id
                where r.volume_dependent and r.route = 'INTERNATIONAL'
                  and not exists (select 1 from carriage_rule_condition k where k.carriage_rule_id = r.id)
                """,
                String.class))
        .isEmpty();
    assertThat(
            jdbc.queryForObject(
                "select count(*) from carriage_rule_condition where source_url not like 'https://%'",
                Long.class))
        .isZero();
  }

  private static void assertVerdict(Verdict verdict, CarriageResult result, String codes) {
    assertThat(verdict.result()).isEqualTo(result);
    assertThat(codes(verdict)).isEqualTo(codes);
    assertThat(verdict.sourceUrl()).startsWith("https://");
  }

  private static String codes(Verdict verdict) {
    return String.join(",", verdict.reasons().stream().map(r -> r.code().name()).toList());
  }

  private static ConditionValues battery(BigDecimal wh, BigDecimal mah, BigDecimal voltage) {
    return new ConditionValues(wh, mah, voltage, null, null, null, null, null);
  }

  private static ConditionValues ml(Integer ml, Boolean aerosol) {
    return new ConditionValues(null, null, null, ml, aerosol, null, null, null).orNull();
  }

  private static ConditionValues tool(BigDecimal blade, ToolType type, BigDecimal length) {
    return new ConditionValues(null, null, null, null, null, blade, type, length).orNull();
  }

  private Map<ItemLocation, Verdict> judge(String name, Route route, ConditionValues conditions) {
    return judge(name, route, new Load(1, 1, conditions, Map.of()));
  }

  private Map<ItemLocation, Verdict> judge(String name, Route route, Load load) {
    long id = id(name);
    return CarriageRules.judge(id, rules.forCatalogItems(List.of(id), route).get(id), load);
  }

  private long id(String name) {
    return jdbc.queryForObject("select id from catalog_item where name = ?", Long.class, name);
  }
}
