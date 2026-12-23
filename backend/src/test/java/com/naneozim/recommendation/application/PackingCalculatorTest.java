package com.naneozim.recommendation.application;

import static com.naneozim.item.domain.ItemCategory.PERSONAL;
import static com.naneozim.item.domain.ItemCategory.REQUIRED;
import static com.naneozim.item.domain.ItemCategory.SHARED;
import static com.naneozim.reference.domain.PackingTag.CAMPING;
import static com.naneozim.reference.domain.PackingTag.COLD;
import static com.naneozim.reference.domain.PackingTag.DRIVE;
import static com.naneozim.reference.domain.PackingTag.DRY;
import static com.naneozim.reference.domain.PackingTag.HOT;
import static com.naneozim.reference.domain.PackingTag.LONG_FLIGHT;
import static com.naneozim.reference.domain.PackingTag.MOSQUITO;
import static com.naneozim.reference.domain.PackingTag.RAINY;
import static com.naneozim.reference.domain.PackingTag.SNOW_SPORT;
import static com.naneozim.reference.domain.PackingTag.STRONG_SUN;
import static com.naneozim.reference.domain.PackingTag.TAP_WATER;
import static com.naneozim.reference.domain.PackingTag.WATER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.naneozim.item.domain.ItemCategory;
import com.naneozim.reference.domain.PackingTag;
import com.naneozim.support.IntegrationTest;
import com.naneozim.trip.domain.Route;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

// 추천 계산(설계 ai-packing 7장 '태그 → 품목표', 작업표 T09). 기준 데이터에 넣은 행은 테스트마다 되돌린다
@IntegrationTest
@Transactional
class PackingCalculatorTest {

  static final Set<ItemCategory> SHARED_REQUIRED = Set.of(SHARED, REQUIRED);

  @Autowired PackingCalculator calculator;
  @Autowired JdbcTemplate jdbc;

  @Test
  void 공용_필수는_분류별로_기본_짐_다음_추천_짐이다() {
    List<SuggestedLine> lines =
        calculator.calculate(
            Route.INTERNATIONAL,
            3,
            List.of(HOT, RAINY, STRONG_SUN, MOSQUITO, WATER),
            SHARED_REQUIRED);

    assertThat(lines)
        .extracting(SuggestedLine::name, SuggestedLine::category, SuggestedLine::recommended)
        .containsExactly(
            tuple("상비약", SHARED, false),
            tuple("멀티탭", SHARED, false),
            tuple("물티슈", SHARED, false),
            tuple("지퍼백", SHARED, false),
            tuple("멀티 어댑터", SHARED, false),
            tuple("모기 기피제", SHARED, true),
            tuple("돗자리", SHARED, true),
            tuple("여권", REQUIRED, false),
            tuple("휴대폰 충전기", REQUIRED, false),
            tuple("지갑", REQUIRED, false));
  }

  @Test
  void 국내와_국제_모두_지역별로_서로_다른_개인_짐을_추천한다() {
    for (Route route : Route.values()) {
      assertThat(recommended(route, 2, List.of(PackingTag.URBAN_TRANSIT), Set.of(PERSONAL)))
          .extracting(SuggestedLine::name)
          .containsExactly("보조 가방", "운동화", "텀블러", "밴드");
      assertThat(recommended(route, 2, List.of(PackingTag.COASTAL), Set.of(PERSONAL)))
          .extracting(SuggestedLine::name)
          .containsExactly("선글라스", "모자", "카메라", "립밤");
      assertThat(recommended(route, 2, List.of(PackingTag.ISLAND_HOPPING), Set.of(PERSONAL)))
          .extracting(SuggestedLine::name)
          .containsExactly("방수팩", "수건", "슬리퍼", "보조 가방");
      assertThat(recommended(route, 2, List.of(PackingTag.HIGHLAND), Set.of(PERSONAL)))
          .extracting(SuggestedLine::name)
          .containsExactly("겉옷", "운동화", "텀블러", "립밤", "선글라스");
      assertThat(recommended(route, 2, List.of(PackingTag.DESERT), Set.of(PERSONAL)))
          .extracting(SuggestedLine::name)
          .containsExactly("스카프", "모자", "선글라스", "립밤", "텀블러");
    }
  }

  @Test
  void 대중교통과_도보_쇼핑이_겹쳐도_운동화와_보조_가방은_한_번씩만_추천한다() {
    assertThat(
            recommended(
                Route.INTERNATIONAL,
                3,
                List.of(PackingTag.URBAN_TRANSIT, PackingTag.WALKING, PackingTag.SHOPPING),
                Set.of(PERSONAL)))
        .extracting(SuggestedLine::name)
        .containsExactly("운동화", "장바구니", "보조 가방", "텀블러", "밴드");
  }

  @Test
  void 해안과_강한_햇볕이_겹쳐도_선글라스는_한_번만_추천하고_물놀이_짐은_빼둔다() {
    assertThat(
            recommended(
                Route.DOMESTIC, 2, List.of(PackingTag.COASTAL, STRONG_SUN), Set.of(PERSONAL)))
        .extracting(SuggestedLine::name)
        .containsExactly("모자", "선글라스", "카메라", "립밤");
  }

  @Test
  void 개인_짐도_같은_방식으로_계산하고_여러_태그의_같은_품목은_한_번만_앞선_순서로_보인다() {
    List<SuggestedLine> recommended =
        recommended(Route.INTERNATIONAL, 3, List.of(SNOW_SPORT, COLD), Set.of(PERSONAL));

    assertThat(recommended)
        .extracting(SuggestedLine::name, SuggestedLine::quantity)
        .containsExactly(tuple("패딩", 1), tuple("목도리", 1), tuple("장갑", 1), tuple("핫팩", 4));
  }

  @Test
  void 같은_품목의_수량은_가장_큰_값이고_순서는_가장_앞선_행을_따른다() {
    // HOT에 핫팩 5개 행을 뒤 순서로 더한다. COLD의 핫팩은 1 + 박당 1 × 3박 = 4
    tagItem("HOT", null, "핫팩", "PERSONAL", 5, 0, 999);

    List<SuggestedLine> recommended =
        recommended(Route.INTERNATIONAL, 3, List.of(COLD, HOT), Set.of(PERSONAL));

    assertThat(recommended)
        .extracting(SuggestedLine::name, SuggestedLine::quantity)
        .containsExactly(
            tuple("반바지", 1),
            tuple("샌들", 1),
            tuple("휴대용 선풍기", 1),
            tuple("패딩", 1),
            tuple("목도리", 1),
            tuple("장갑", 1),
            tuple("핫팩", 5));
  }

  @Test
  void 기본_목록에_있는_품목은_추천에서_뺀다() {
    tagItem("MOSQUITO", null, "상비약", "SHARED", 2, 0, 1);

    List<SuggestedLine> lines =
        calculator.calculate(Route.INTERNATIONAL, 3, List.of(MOSQUITO), Set.of(SHARED));

    assertThat(lines).filteredOn(l -> l.name().equals("상비약")).hasSize(1);
    assertThat(lines)
        .filteredOn(SuggestedLine::recommended)
        .extracting(SuggestedLine::name)
        .containsExactly("모기 기피제");
  }

  @Test
  void 노선이_맞는_행만_쓴다() {
    assertThat(recommended(Route.INTERNATIONAL, 2, List.of(CAMPING), Set.of(SHARED)))
        .extracting(SuggestedLine::name)
        .containsExactly("돗자리", "손전등");
    assertThat(recommended(Route.DOMESTIC, 2, List.of(CAMPING), Set.of(SHARED)))
        .extracting(SuggestedLine::name)
        .containsExactly("휴대용 버너", "부탄가스", "돗자리", "손전등");
    assertThat(recommended(Route.DOMESTIC, 2, List.of(DRIVE, LONG_FLIGHT), Set.of(PERSONAL)))
        .isEmpty();
    assertThat(recommended(Route.INTERNATIONAL, 2, List.of(DRIVE, LONG_FLIGHT), Set.of(PERSONAL)))
        .extracting(SuggestedLine::name)
        .containsExactly("목베개", "안대", "국제운전면허증");
  }

  @Test
  void 당일치기에_수량이_0인_짐은_뺀다() {
    assertThat(recommended(Route.DOMESTIC, 0, List.of(DRY), Set.of(PERSONAL)))
        .extracting(SuggestedLine::name)
        .containsExactly("립밤", "핸드크림");
    assertThat(recommended(Route.DOMESTIC, 2, List.of(DRY), Set.of(PERSONAL)))
        .extracting(SuggestedLine::name, SuggestedLine::quantity)
        .containsExactly(tuple("립밤", 1), tuple("핸드크림", 1), tuple("마스크팩", 2));
    assertThat(calculator.calculate(Route.DOMESTIC, 0, List.of(), Set.of(PERSONAL)))
        .extracting(SuggestedLine::name)
        .doesNotContain("상의", "속옷", "양말");
  }

  @Test
  void 반입_규칙이_있는_품목은_반입_주의다() {
    List<SuggestedLine> lines =
        calculator.calculate(
            Route.DOMESTIC, 2, List.of(TAP_WATER, CAMPING, MOSQUITO), Set.of(SHARED, PERSONAL));

    assertThat(lines)
        .filteredOn(SuggestedLine::carriageCaution)
        .extracting(SuggestedLine::name)
        .contains("손소독제", "부탄가스", "선크림", "보조배터리")
        .doesNotContain("상의", "속옷", "양말");
  }

  @Test
  void 태그가_없으면_기본_짐만_준다() {
    List<SuggestedLine> lines = calculator.calculate(Route.DOMESTIC, 2, List.of(), SHARED_REQUIRED);

    assertThat(lines).noneMatch(SuggestedLine::recommended);
    assertThat(lines)
        .extracting(SuggestedLine::name)
        .containsExactly("상비약", "멀티탭", "물티슈", "지퍼백", "신분증", "휴대폰 충전기", "지갑");
  }

  private List<SuggestedLine> recommended(
      Route route, int nights, List<PackingTag> tags, Set<ItemCategory> categories) {
    return calculator.calculate(route, nights, tags, categories).stream()
        .filter(SuggestedLine::recommended)
        .toList();
  }

  private void tagItem(
      String tag, String route, String item, String category, int base, int perNight, int order) {
    jdbc.update(
        """
        insert into tag_item (tag, route, catalog_item_id, category, base_quantity, per_night_quantity,
                              sort_order, reviewed_at)
        select ?, ?, id, ?, ?, ?, ?, date '2026-12-21' from catalog_item where name = ?
        """,
        tag,
        route,
        category,
        base,
        perNight,
        order,
        item);
  }
}
