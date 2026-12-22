package com.naneozim.reference.application;

import com.naneozim.reference.domain.CatalogNames;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 품목 기준 데이터. SQL로 직접 고치므로 캐시하지 않는다(api.md 공통 조회 비용). */
@Service
public class Catalog {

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
              exists (select 1 from carriage_rule r where r.catalog_item_id = c.id), c.name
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

  /** 번호로 찾은 품목. 이름 확인에서 고른 품목을 저장할 때 쓴다(openapi CreateItemRequest.catalogItemId). */
  @Transactional(readOnly = true)
  public Optional<CatalogMatch> byId(long catalogItemId) {
    return jdbc.sql(
            """
            select c.id, c.default_weight_g,
              exists (select 1 from carriage_rule r where r.catalog_item_id = c.id), c.name
            from catalog_item c
            where c.id = ?
            """)
        .param(catalogItemId)
        .query(
            (rs, i) ->
                new CatalogMatch(rs.getLong(1), rs.getInt(2), rs.getBoolean(3), rs.getString(4)))
        .optional();
  }

  /** 품목 사전 전체(번호 순). 이름 매칭이 후보 목록으로 보낸다. 품목은 마이그레이션으로만 늘어 사람이 검토한 것뿐이다. */
  @Transactional(readOnly = true)
  public List<CatalogEntry> entries() {
    return jdbc.sql("select id, name from catalog_item order by id")
        .query((rs, i) -> new CatalogEntry(rs.getLong(1), rs.getString(2)))
        .list();
  }
}
