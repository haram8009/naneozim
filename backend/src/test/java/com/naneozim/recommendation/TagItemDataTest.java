package com.naneozim.recommendation;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.recommendation.application.CurrentTagSet;
import com.naneozim.reference.application.Catalog;
import com.naneozim.reference.application.CatalogMatch;
import com.naneozim.support.IntegrationTest;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

// 태그 → 품목표와 새 품목 4개(V11, 설계 ai-packing 7장 '태그 → 품목표', log 12/21 태그 기준과 품목표)
@IntegrationTest
class TagItemDataTest {

  @Autowired JdbcTemplate jdbc;
  @Autowired Catalog catalog;

  @Test
  void 기존_품목과_지역별_개인_추천_품목을_모두_적재한다() {
    record Item(String tag, LocalDate reviewedAt, int sortOrder) {}
    var items =
        jdbc
            .query(
                "select tag, reviewed_at, sort_order from tag_item",
                (rs, i) ->
                    new Item(rs.getString(1), rs.getObject(2, LocalDate.class), rs.getInt(3)))
            .stream()
            .filter(item -> CurrentTagSet.includes(item.tag()))
            .toList();
    assertThat(items).hasSize(63);
    assertThat(items)
        .extracting(Item::reviewedAt)
        .containsOnly(LocalDate.of(2026, 12, 21), LocalDate.of(2026, 12, 23));
    assertThat(items).extracting(Item::sortOrder).doesNotHaveDuplicates();
    for (String tag : List.of("URBAN_TRANSIT", "COASTAL", "ISLAND_HOPPING", "HIGHLAND", "DESERT")) {
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from tag_item where tag = ? and category = 'PERSONAL' and route is null and base_quantity = 1 and per_night_quantity = 0",
                  Integer.class,
                  tag))
          .as(tag)
          .isGreaterThanOrEqualTo(4);
    }
  }

  @Test
  void 새_품목_네_개는_예상_무게와_함께_들어간다() {
    assertThat(
            jdbc.queryForList(
                """
                select name, default_weight_g from catalog_item
                where name in ('핫팩', '방수팩', '아쿠아슈즈', '스카프') order by name
                """))
        .containsExactly(
            Map.of("name", "방수팩", "default_weight_g", 30),
            Map.of("name", "스카프", "default_weight_g", 100),
            Map.of("name", "아쿠아슈즈", "default_weight_g", 300),
            Map.of("name", "핫팩", "default_weight_g", 50));
  }

  @Test
  void 새_품목은_자기_이름과_별칭으로_찾는다() {
    assertSameItem("핫팩", "핫 팩", "손난로", "붙이는 핫팩", "주머니난로");
    assertSameItem("방수팩", "방수케이스", "방수파우치", "휴대폰 방수팩", "핸드폰방수팩");
    assertSameItem("아쿠아슈즈", "워터슈즈", "물놀이 신발", "아쿠아신발");
    assertSameItem("스카프", "숄", "스톨");
    assertThat(catalog.match("머플러")).isEqualTo(catalog.match("목도리"));
  }

  @Test
  void 새_품목에는_반입_규칙이_없다() {
    assertThat(catalog.match("핫팩")).map(CatalogMatch::restricted).contains(false);
    assertThat(catalog.match("방수팩")).map(CatalogMatch::restricted).contains(false);
  }

  @Test
  void 수량과_노선은_표대로다() {
    assertThat(row("COLD", "핫팩")).isEqualTo(List.of("PERSONAL", "-", 1, 1));
    assertThat(row("SNOW_SPORT", "핫팩")).isEqualTo(List.of("PERSONAL", "-", 1, 1));
    assertThat(row("DRY", "마스크팩")).isEqualTo(List.of("PERSONAL", "-", 0, 1));
    assertThat(row("DUST", "마스크")).isEqualTo(List.of("PERSONAL", "-", 1, 1));
    assertThat(row("LONG_FLIGHT", "목베개")).isEqualTo(List.of("PERSONAL", "INTERNATIONAL", 1, 0));
    assertThat(row("LONG_FLIGHT", "안대")).isEqualTo(List.of("PERSONAL", "INTERNATIONAL", 1, 0));
    assertThat(row("DRIVE", "국제운전면허증")).isEqualTo(List.of("PERSONAL", "INTERNATIONAL", 1, 0));
    assertThat(row("CAMPING", "휴대용 버너")).isEqualTo(List.of("SHARED", "DOMESTIC", 1, 0));
    assertThat(row("CAMPING", "부탄가스")).isEqualTo(List.of("SHARED", "DOMESTIC", 1, 0));
    assertThat(row("CAMPING", "손전등")).isEqualTo(List.of("SHARED", "-", 1, 0));
    assertThat(row("CAMPING", "담요")).isEqualTo(List.of("PERSONAL", "-", 1, 0));
    assertThat(row("MOSQUITO", "모기 기피제")).isEqualTo(List.of("SHARED", "-", 1, 0));
    assertThat(row("TAP_WATER", "손소독제")).isEqualTo(List.of("SHARED", "-", 1, 0));
    assertThat(row("WATER", "돗자리")).isEqualTo(List.of("SHARED", "-", 1, 0));
  }

  @Test
  void 필수_추천은_없고_같은_품목은_태그가_달라도_분류가_같다() {
    assertThat(
            jdbc.queryForObject(
                "select count(*) from tag_item where category = 'REQUIRED'", Integer.class))
        .isZero();
    assertThat(
            jdbc.queryForObject(
                """
                select count(*) from (select catalog_item_id from tag_item
                  group by catalog_item_id having count(distinct category) > 1) x
                """,
                Integer.class))
        .isZero();
  }

  @Test
  void 기본_목록에_있는_품목은_넣지_않는다() {
    assertThat(
            jdbc.queryForObject(
                """
                select count(*) from tag_item ti
                where exists (select 1 from packing_template t
                              where t.catalog_item_id = ti.catalog_item_id)
                """,
                Integer.class))
        .isZero();
  }

  private void assertSameItem(String name, String... aliases) {
    assertThat(catalog.match(name)).isPresent();
    for (String alias : aliases) {
      assertThat(catalog.match(alias)).as(alias).isEqualTo(catalog.match(name));
    }
  }

  private List<Object> row(String tag, String itemName) {
    return jdbc.queryForObject(
        """
        select ti.category, coalesce(ti.route, '-'), ti.base_quantity, ti.per_night_quantity
        from tag_item ti join catalog_item c on c.id = ti.catalog_item_id
        where ti.tag = ? and c.name = ?
        """,
        (rs, i) -> List.of(rs.getString(1), rs.getString(2), rs.getInt(3), rs.getInt(4)),
        tag,
        itemName);
  }
}
