package com.naneozim.recommendation.application;

import java.sql.Array;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 이름 매칭 결과 저장(catalog_suggestion). 모델 호출이 끝난 뒤 짧은 트랜잭션 하나로 넣기만 한다. 후보가 있는 결과만 넣고 읽는다(log 12/23 이름
 * 매칭의 빈 답). 예전에 저장된 빈 행은 없는 것으로 본다.
 */
@Component
class CatalogSuggestionStore {

  record Key(String nameKey, int catalogVersion, int promptVersion) {}

  private final JdbcClient jdbc;

  CatalogSuggestionStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Transactional(readOnly = true)
  public Optional<List<Long>> find(Key key) {
    return jdbc.sql(
            """
            select catalog_item_ids from catalog_suggestion
            where name_key = ? and catalog_version = ? and prompt_version = ?
              and cardinality(catalog_item_ids) > 0
            """)
        .params(key.nameKey(), key.catalogVersion(), key.promptVersion())
        .query((rs, i) -> ids(rs.getArray(1)))
        .optional();
  }

  /** 같은 키를 다른 요청이 먼저 넣었으면 그 행을 둔다. 예전에 저장된 빈 행만 새 후보로 바꾼다. */
  @Transactional
  public void save(Key key, List<Long> ids) {
    jdbc.sql(
            """
            insert into catalog_suggestion
              (name_key, catalog_version, prompt_version, catalog_item_ids, created_at)
            values (?, ?, ?, cast(? as bigint[]), now())
            on conflict (name_key, catalog_version, prompt_version) do update
              set catalog_item_ids = excluded.catalog_item_ids, created_at = excluded.created_at
              where cardinality(catalog_suggestion.catalog_item_ids) = 0
            """)
        .params(
            key.nameKey(),
            key.catalogVersion(),
            key.promptVersion(),
            ids.stream().map(String::valueOf).collect(Collectors.joining(",", "{", "}")))
        .update();
  }

  private static List<Long> ids(Array array) throws SQLException {
    return Arrays.stream((Long[]) array.getArray()).toList();
  }
}
