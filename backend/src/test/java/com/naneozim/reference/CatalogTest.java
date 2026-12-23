package com.naneozim.reference;

import static org.assertj.core.api.Assertions.assertThat;

import com.naneozim.reference.application.Catalog;
import com.naneozim.reference.application.CatalogMatch;
import com.naneozim.reference.domain.CatalogNames;
import com.naneozim.support.IntegrationTest;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

// 품목 맞추기와 기준 데이터(data-model 기준 데이터, log 12/10 품목 이름 정규화)
@IntegrationTest
class CatalogTest {

  @Autowired Catalog catalog;
  @Autowired JdbcTemplate jdbc;

  @Test
  void 모든_사전_품목에_용도_태그가_있다() {
    List<String> tags = jdbc.queryForList("select purpose_tag from catalog_item", String.class);

    assertThat(tags).hasSize(105).allSatisfy(tag -> assertThat(tag).isNotBlank());
    assertThat(tags).doesNotContain("미분류");
    assertThat(tags.stream().distinct()).hasSize(47);
  }

  @Test
  @Transactional
  void 이전_버전이_용도_태그를_생략하면_미분류로_저장한다() {
    String tag =
        jdbc.queryForObject(
            """
            insert into catalog_item (name, default_weight_g)
            values ('이전 버전 테스트 품목', 10) returning purpose_tag
            """,
            String.class);

    assertThat(tag).isEqualTo("미분류");
  }

  @Test
  void 기본_추천_사전전용_품목의_별칭도_같은_용도_태그를_가리킨다() {
    assertThat(purposeTag("배터리팩")).isEqualTo("충전·전원");
    assertThat(purposeTag("백팩")).isEqualTo("추가 수납");
    assertThat(purposeTag("수영모")).isEqualTo("수영장 이용");
    assertThat(purposeTag("수영복")).isEqualTo("물놀이");
  }

  private String purposeTag(String alias) {
    return jdbc.queryForObject(
        """
        select c.purpose_tag from catalog_item c
        join catalog_alias a on a.catalog_item_id = c.id
        where a.alias = ?
        """,
        String.class,
        alias);
  }

  @Test
  void 띄어쓰기가_달라도_같은_품목을_찾는다() {
    Optional<CatalogMatch> spaced = catalog.match(" 보조 배터리 ");
    Optional<CatalogMatch> joined = catalog.match("보조배터리");

    assertThat(spaced).isPresent();
    assertThat(spaced).isEqualTo(joined);
    assertThat(spaced.get().defaultWeightG()).isEqualTo(200);
  }

  @Test
  void 별칭으로_품목을_찾는다() {
    assertThat(catalog.match("썬크림")).isEqualTo(catalog.match("선크림")).isPresent();
  }

  @Test
  void 영문은_대소문자를_가리지_않는다() {
    assertThat(catalog.match("USIM")).isEqualTo(catalog.match("usim")).isPresent();
  }

  @Test
  void 목폴라는_상의다() {
    assertThat(catalog.match("목폴라")).isEqualTo(catalog.match("상의")).isPresent();
  }

  @Test
  void 뜻이_여럿인_가스는_어느_품목과도_맞추지_않는다() {
    // 부탄가스에 맞추면 반입 규칙(#30)이 다른 가스도 같은 판정을 받는다. 맞지 않으면 '확인 필요'
    assertThat(catalog.match("가스")).isEmpty();
  }

  @Test
  void 맞는_품목이_없으면_비어_있다() {
    assertThat(catalog.match("할머니가 주신 부적")).isEmpty();
  }

  @Test
  void 정규화는_NFC로_맞추고_모든_공백을_지우고_소문자로_바꾼다() {
    String decomposed = "강"; // '강'을 자모로 나눈 것
    assertThat(CatalogNames.normalize(" A " + decomposed + "\tB ")).isEqualTo("a강b");
  }

  @Test
  void 저장된_별칭은_모두_정규화한_모양이다() {
    List<String> aliases = jdbc.queryForList("select alias from catalog_alias", String.class);

    assertThat(aliases).hasSizeGreaterThan(100);
    assertThat(aliases).allSatisfy(a -> assertThat(CatalogNames.normalize(a)).isEqualTo(a));
  }

  @Test
  void 국제_기본_목록은_19개이고_여권이_필수다() {
    assertThat(template("INTERNATIONAL"))
        .hasSize(19)
        .contains("REQUIRED 여권", "SHARED 멀티 어댑터")
        .doesNotContain("REQUIRED 신분증");
  }

  @Test
  void 국내_기본_목록은_18개이고_신분증이_필수다() {
    assertThat(template("DOMESTIC"))
        .hasSize(18)
        .contains("REQUIRED 신분증", "SHARED 상비약", "PERSONAL 속옷")
        .doesNotContain("REQUIRED 여권", "SHARED 멀티 어댑터");
  }

  @Test
  void 당일치기에도_기본_목록은_15개_이상이다() {
    // 수량이 기본 + 박당 × 0 = 0인 품목은 만들지 않는다(log 12/10 당일치기 기본 목록). S5·NT14는 15~20개
    for (String route : List.of("DOMESTIC", "INTERNATIONAL")) {
      Integer dayTrip =
          jdbc.queryForObject(
              """
              select count(*) from packing_template
              where (route is null or route = ?) and base_quantity > 0
              """,
              Integer.class,
              route);
      assertThat(dayTrip).as(route).isBetween(15, 20);
    }
  }

  private List<String> template(String route) {
    return jdbc.queryForList(
        """
        select t.category || ' ' || c.name from packing_template t
        join catalog_item c on c.id = t.catalog_item_id
        where t.route is null or t.route = ?
        """,
        String.class,
        route);
  }

  @Test
  void 품목_이름은_모두_자기_품목의_별칭이다() {
    List<String> names = jdbc.queryForList("select name from catalog_item", String.class);

    assertThat(names).hasSizeGreaterThanOrEqualTo(90);
    assertThat(names)
        .allSatisfy(
            name -> {
              Long id =
                  jdbc.queryForObject(
                      "select id from catalog_item where name = ?", Long.class, name);
              assertThat(catalog.match(name)).map(CatalogMatch::catalogItemId).contains(id);
            });
  }
}
