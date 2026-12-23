package com.naneozim.reference.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.reference.domain.CatalogNames;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 품목 기준 데이터. SQL로 직접 고치므로 캐시하지 않는다(api.md 공통 조회 비용). */
@Service
public class Catalog {

  private static final int MAX_QUERY_LENGTH = 20;
  private static final int MAX_HITS = 10;

  private final JdbcClient jdbc;

  Catalog(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** 짐 이름과 맞는 품목. 정규화한 이름으로 별칭을 찾는다(api.md 짐 입력 규칙). */
  @Transactional(readOnly = true)
  public Optional<CatalogMatch> match(String name) {
    return jdbc.sql(
            """
            select c.id, c.default_weight_g,
              c.restricted, c.name
            from catalog_alias a
            join catalog_item c on c.id = a.catalog_item_id
            where a.alias = ?
            """)
        .param(CatalogNames.normalize(name))
        .query(
            (rs, i) ->
                new CatalogMatch(rs.getLong(1), rs.getInt(2), rs.getBoolean(3), rs.getString(4)))
        .optional();
  }

  /** {@link #match}를 여러 이름에 한 번에 한다. 키는 정규화한 이름이고, 맞는 품목이 없는 이름은 담지 않는다. */
  @Transactional(readOnly = true)
  public Map<String, CatalogMatch> matchAll(Collection<String> names) {
    Map<String, CatalogMatch> found = new HashMap<>();
    if (names.isEmpty()) {
      return found;
    }
    jdbc.sql(
            """
            select c.id, c.default_weight_g,
              c.restricted, c.name, a.alias
            from catalog_alias a
            join catalog_item c on c.id = a.catalog_item_id
            where a.alias in (:keys)
            """)
        .param("keys", names.stream().map(CatalogNames::normalize).distinct().toList())
        .query(
            rs -> {
              found.put(
                  rs.getString(5),
                  new CatalogMatch(rs.getLong(1), rs.getInt(2), rs.getBoolean(3), rs.getString(4)));
            });
    return found;
  }

  /** {@link #byId}를 여러 번호에 한 번에 한다. 없는 번호는 담지 않는다. */
  @Transactional(readOnly = true)
  public Map<Long, CatalogMatch> byIds(Collection<Long> catalogItemIds) {
    Map<Long, CatalogMatch> found = new HashMap<>();
    if (catalogItemIds.isEmpty()) {
      return found;
    }
    jdbc.sql(
            """
            select c.id, c.default_weight_g,
              c.restricted, c.name
            from catalog_item c
            where c.id in (:ids)
            """)
        .param("ids", catalogItemIds.stream().distinct().toList())
        .query(
            rs -> {
              found.put(
                  rs.getLong(1),
                  new CatalogMatch(rs.getLong(1), rs.getInt(2), rs.getBoolean(3), rs.getString(4)));
            });
    return found;
  }

  /** 번호로 찾은 품목. 이름 확인에서 고른 품목을 저장할 때 쓴다(openapi CreateItemRequest.catalogItemId). */
  @Transactional(readOnly = true)
  public Optional<CatalogMatch> byId(long catalogItemId) {
    return jdbc.sql(
            """
            select c.id, c.default_weight_g,
              c.restricted, c.name
            from catalog_item c
            where c.id = ?
            """)
        .param(catalogItemId)
        .query(
            (rs, i) ->
                new CatalogMatch(rs.getLong(1), rs.getInt(2), rs.getBoolean(3), rs.getString(4)))
        .optional();
  }

  /**
   * 검색어가 이름이나 별칭에 들어 있는 품목(api.md 품목 사전 검색). 사람이 고를 후보라 {@link #match}와 달리 부분만 같아도 찾는다. 표준명도 별칭으로
   * 들어 있어 별칭만 본다. 검색어의 %와 _가 와일드카드가 되지 않게 LIKE 대신 strpos를 쓴다.
   */
  @Transactional(readOnly = true)
  public List<CatalogHit> search(String query) {
    String key = CatalogNames.normalize(query);
    String stripped = query.strip();
    int length = stripped.codePointCount(0, stripped.length()); // 짐 이름과 같은 방법
    // PostgreSQL은 NUL이 든 문자열을 받지 않는다
    if (key.isEmpty() || length > MAX_QUERY_LENGTH || key.indexOf('\0') >= 0) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    return jdbc.sql(
            """
            with matched as (
              select c.id, c.name, c.default_weight_g, a.alias,
                case when a.alias = :key then 0 when strpos(a.alias, :key) = 1 then 1 else 2 end
                  as step,
                a.alias = lower(regexp_replace(c.name, '\\s', '', 'g')) as is_name
              from catalog_alias a
              join catalog_item c on c.id = a.catalog_item_id
              where strpos(a.alias, :key) > 0
            ), best as (
              select distinct on (id) *
              from matched
              order by id, step, is_name desc, alias collate "C"
            )
            select id, name, default_weight_g, case when is_name then null else alias end
            from best
            order by step, name collate "C"
            limit :max
            """)
        .param("key", key)
        .param("max", MAX_HITS)
        .query(
            (rs, i) ->
                new CatalogHit(rs.getLong(1), rs.getString(2), rs.getInt(3), rs.getString(4)))
        .list();
  }

  /** 이 중 위험 품목. 위치를 꼭 골라야 확정할 수 있다(S10·S19). */
  @Transactional(readOnly = true)
  public Set<Long> restricted(Collection<Long> catalogItemIds) {
    if (catalogItemIds.isEmpty()) {
      return Set.of();
    }
    return Set.copyOf(
        jdbc.sql("select id from catalog_item where restricted and id in (:ids)")
            .param("ids", List.copyOf(catalogItemIds))
            .query(Long.class)
            .list());
  }

  /** 품목 사전 전체(번호 순). 이름 매칭이 후보 목록으로 보낸다. 품목은 마이그레이션으로만 늘어 사람이 검토한 것뿐이다. */
  @Transactional(readOnly = true)
  public List<CatalogEntry> entries() {
    return jdbc.sql("select id, name from catalog_item order by id")
        .query((rs, i) -> new CatalogEntry(rs.getLong(1), rs.getString(2)))
        .list();
  }
}
