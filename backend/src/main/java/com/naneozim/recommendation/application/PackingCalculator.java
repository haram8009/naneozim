package com.naneozim.recommendation.application;

import com.naneozim.item.domain.ItemCategory;
import com.naneozim.reference.domain.PackingTag;
import com.naneozim.trip.domain.Route;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 기본 짐과 태그 추천 짐 계산(설계 ai-packing 7장 '태그 → 품목표'). 기본 짐은 기본 목록 틀(packing_template), 추천 짐은 태그 →
 * 품목표(tag_item)에서 고른다. 방장의 공용·필수 짐과 멤버의 개인 짐이 분류만 바꿔 같이 쓴다.
 *
 * <ul>
 *   <li>노선이 맞는 행만 쓰고, 수량은 기본 + 박당 × 박 수이며 0이면 뺀다(당일치기).
 *   <li>그 노선의 기본 목록에 있는 품목은 추천에서 뺀다.
 *   <li>여러 태그가 같은 품목을 가리키면 한 번만 넣는다. 수량은 가장 큰 값, 분류와 순서는 sort_order가 가장 앞선 행을 따른다.
 *   <li>반입 규칙이 있는 품목은 반입 주의다.
 * </ul>
 */
@Service
public class PackingCalculator {

  private static final String CAUTION =
      "exists (select 1 from carriage_rule r where r.catalog_item_id = c.id)";

  private final JdbcClient jdbc;

  PackingCalculator(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /**
   * 고른 분류의 짐을 분류 순서(공용, 필수, 개인)로, 분류 안에서는 기본 짐 다음 추천 짐 순서로 준다. 각 묶음은 sort_order 순서다.
   *
   * @param nights 박 수(종료일 − 출발일). 0이면 당일치기
   * @param tags 비어 있으면 기본 짐만
   */
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public List<SuggestedLine> calculate(
      Route route, int nights, Collection<PackingTag> tags, Set<ItemCategory> categories) {
    List<Row> rows = new ArrayList<>(defaults(route, nights));
    if (!tags.isEmpty()) {
      rows.addAll(recommended(route, nights, tags));
    }
    return rows.stream()
        .filter(row -> categories.contains(row.line().category()))
        .sorted(
            Comparator.comparing((Row row) -> row.line().category())
                .thenComparing(row -> row.line().recommended())
                .thenComparingInt(Row::sortOrder))
        .map(Row::line)
        .toList();
  }

  private List<Row> defaults(Route route, int nights) {
    return jdbc.sql(
            """
            select c.id, c.name, t.category,
                   t.base_quantity + t.per_night_quantity * :nights as quantity, t.sort_order,
            """
                + CAUTION
                + """
             as caution
            from packing_template t
            join catalog_item c on c.id = t.catalog_item_id
            where (t.route is null or t.route = :route)
              and t.lodging_type is null
              and t.base_quantity + t.per_night_quantity * :nights > 0
            """)
        .param("nights", nights)
        .param("route", route.name())
        .query((rs, i) -> row(rs, false))
        .list();
  }

  private List<Row> recommended(Route route, int nights, Collection<PackingTag> tags) {
    return jdbc.sql(
            """
            select c.id, c.name, (array_agg(ti.category order by ti.sort_order))[1] as category,
                   max(ti.base_quantity + ti.per_night_quantity * :nights) as quantity,
                   min(ti.sort_order) as sort_order,
            """
                + CAUTION
                + """
             as caution
            from tag_item ti
            join catalog_item c on c.id = ti.catalog_item_id
            where ti.tag in (:tags)
              and (ti.route is null or ti.route = :route)
              and not exists (select 1 from packing_template t
                              where t.catalog_item_id = ti.catalog_item_id
                                and (t.route is null or t.route = :route)
                                and t.lodging_type is null)
            group by c.id, c.name
            having max(ti.base_quantity + ti.per_night_quantity * :nights) > 0
            """)
        .param("nights", nights)
        .param("route", route.name())
        .param("tags", tags.stream().map(Enum::name).toList())
        .query((rs, i) -> row(rs, true))
        .list();
  }

  private static Row row(ResultSet rs, boolean recommended) throws SQLException {
    return new Row(
        new SuggestedLine(
            rs.getLong("id"),
            rs.getString("name"),
            ItemCategory.valueOf(rs.getString("category")),
            rs.getInt("quantity"),
            recommended,
            rs.getBoolean("caution")),
        rs.getInt("sort_order"));
  }

  private record Row(SuggestedLine line, int sortOrder) {}
}
