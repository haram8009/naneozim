package com.naneozim.reference.application;

import com.naneozim.reference.domain.CatalogNames;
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
              exists (select 1 from carriage_rule r where r.catalog_item_id = c.id)
            from catalog_alias a
            join catalog_item c on c.id = a.catalog_item_id
            where a.alias = ?
            """)
        .param(CatalogNames.normalize(name))
        .query((rs, i) -> new CatalogMatch(rs.getLong(1), rs.getInt(2), rs.getBoolean(3)))
        .optional();
  }
}
