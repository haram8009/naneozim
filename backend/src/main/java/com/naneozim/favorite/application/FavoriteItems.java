package com.naneozim.favorite.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.common.security.LoginAccounts;
import com.naneozim.favorite.domain.FavoriteItem;
import com.naneozim.favorite.domain.FavoriteKey;
import com.naneozim.item.application.ItemService;
import com.naneozim.item.domain.ConditionValues;
import com.naneozim.item.domain.ItemLocation;
import com.naneozim.reference.application.Catalog;
import com.naneozim.reference.application.CatalogMatch;
import com.naneozim.reference.domain.CatalogNames;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * 자주 챙기는 짐 관리(S28 #451). 모든 쿼리에 user_id를 넣어 남의 것은 없는 것과 같다. 쓰기는 계정 행을 먼저 잠가 한 계정에서 하나씩 한다: 여러 건을
 * 순서만 바꿔 동시에 저장해도 교착하지 않고, 이름을 바꿀 때의 중복 확인도 그사이 어긋나지 않는다. 회원 탈퇴도 계정 행부터 잠근다.
 */
@Service
public class FavoriteItems {

  private static final String SELECT =
      """
      select f.id, f.name, f.catalog_item_id, c.name as catalog_item_name, f.quantity, f.weight_g,
        f.weight_estimated, f.location, f.conditions, f.version
      from favorite_item f
      left join catalog_item c on c.id = f.catalog_item_id
      where f.user_id = :user
      """;

  private final JdbcClient jdbc;
  private final LoginAccounts accounts;
  private final Catalog catalog;
  private final JsonMapper json;

  FavoriteItems(JdbcClient jdbc, LoginAccounts accounts, Catalog catalog, JsonMapper json) {
    this.jdbc = jdbc;
    this.accounts = accounts;
    this.catalog = catalog;
    this.json = json;
  }

  /** 저장 결과. created가 false면 이미 있던 짐이고 값은 바꾸지 않았다. */
  public record Saved(FavoriteItem item, boolean created) {}

  /** 최근에 저장한 것부터. */
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public List<FavoriteItem> list(long userId) {
    accounts.require(userId);
    return jdbc.sql(SELECT + " order by f.id desc")
        .param("user", userId)
        .query((rs, i) -> item(rs))
        .list();
  }

  /** 보낸 순서대로 저장하고, 추천에서 뺀 짐이면 제외를 푼다. 한 행이라도 틀리면 모두 되돌린다. */
  @Transactional
  public List<Saved> add(long userId, List<NewFavorite> rows) {
    accounts.lockForUpdate(userId);
    List<Saved> saved = new ArrayList<>();
    for (NewFavorite row : rows) {
      saved.add(add(userId, row));
    }
    return saved;
  }

  private Saved add(long userId, NewFavorite in) {
    String name = validName(in.name());
    Optional<CatalogMatch> match =
        in.catalogItemId() != null ? chosen(in.catalogItemId()) : catalog.match(name);
    Long catalogItemId = match.map(CatalogMatch::catalogItemId).orElse(null);
    Integer estimate = match.map(CatalogMatch::defaultWeightG).orElse(null);
    String key = FavoriteKey.of(catalogItemId, name);
    int created =
        jdbc.sql(
                """
                insert into favorite_item (user_id, name, catalog_item_id, identity_key, quantity,
                  weight_g, weight_estimated, location, conditions)
                values (:user, :name, :catalog, :key, :quantity, :weight, :estimated, :location,
                  cast(:conditions as jsonb))
                on conflict (user_id, identity_key) do nothing
                """)
            .param("user", userId)
            .param("name", name)
            .param("catalog", catalogItemId, Types.BIGINT)
            .param("key", key)
            .param("quantity", in.quantity() == null ? 1 : in.quantity())
            .param("weight", in.weightG() != null ? in.weightG() : estimate, Types.INTEGER)
            .param("estimated", in.weightG() == null && estimate != null)
            .param("location", text(in.location()), Types.VARCHAR)
            .param(
                "conditions",
                text(in.conditions() == null ? null : in.conditions().orNull()),
                Types.VARCHAR)
            .update();
    FavoriteItem item =
        jdbc.sql(SELECT + " and f.identity_key = :key")
            .param("user", userId)
            .param("key", key)
            .query((rs, i) -> item(rs))
            .single();
    clearExclusion(userId, key);
    return new Saved(item, created == 1);
  }

  /** 짐 수정(ItemUpdater)과 같은 순서로 본다: 없는 짐 404, 없는 품목 400, version 409. 다른 짐이 되면 그 짐의 제외를 푼다. */
  @Transactional
  public FavoriteItem update(
      long userId, long id, FavoriteChange in, Function<FavoriteItem, Record> view) {
    accounts.lockForUpdate(userId);
    FavoriteItem now = find(userId, id);
    Optional<CatalogMatch> chosen =
        in.catalogItemId() != null ? chosen(in.catalogItemId()) : Optional.empty();
    if (now.version() != in.version()) {
      throw ApiException.conflict(
          ErrorCode.ITEM_VERSION_CONFLICT, "다른 기기에서 먼저 바꿨어요.", view.apply(now));
    }
    FavoriteItem next = change(now, in, chosen);
    if (next.equals(now)) {
      return now;
    }
    String key = FavoriteKey.of(next.catalogItemId(), next.name());
    requireNoOther(userId, id, key);
    jdbc.sql(
            """
            update favorite_item
            set name = :name, catalog_item_id = :catalog, identity_key = :key, quantity = :quantity,
              weight_g = :weight, weight_estimated = :estimated, location = :location,
              conditions = cast(:conditions as jsonb),
              version = version + 1, updated_at = now()
            where id = :id and user_id = :user
            """)
        .param("name", next.name())
        .param("catalog", next.catalogItemId(), Types.BIGINT)
        .param("key", key)
        .param("quantity", next.quantity())
        .param("weight", next.weightG(), Types.INTEGER)
        .param("estimated", next.weightEstimated())
        .param("location", text(next.location()), Types.VARCHAR)
        .param("conditions", text(next.conditions()), Types.VARCHAR)
        .param("id", id)
        .param("user", userId)
        .update();
    if (!key.equals(FavoriteKey.of(now.catalogItemId(), now.name()))) {
      clearExclusion(userId, key);
    }
    return find(userId, id);
  }

  /** 지운 짐은 다시 추천하지 않는다(F-02-08). 여행방의 짐은 이 표를 가리키지 않아 그대로다. */
  @Transactional
  public void delete(long userId, long id) {
    accounts.lockForUpdate(userId);
    jdbc.sql(
            """
            insert into recommendation_exclusion (user_id, identity_key, name)
            select user_id, identity_key, name from favorite_item
            where id = :id and user_id = :user
            on conflict (user_id, identity_key) do nothing
            """)
        .param("id", id)
        .param("user", userId)
        .update();
    int deleted =
        jdbc.sql("delete from favorite_item where id = :id and user_id = :user")
            .param("id", id)
            .param("user", userId)
            .update();
    if (deleted == 0) {
      throw ApiException.of(ErrorCode.ITEM_NOT_FOUND);
    }
  }

  /**
   * 이름이나 고른 품목이 바뀌면 품목을 다시 정하고, 직접 넣지 않은 무게는 새 품목의 예상 무게로 바꾼다. 다른 품목이 되면 추가 조건을 비운다(짐 이름 바꾸기와 같다).
   */
  private FavoriteItem change(FavoriteItem now, FavoriteChange in, Optional<CatalogMatch> chosen) {
    String name = in.name() == null ? now.name() : validName(in.name());
    Long catalogItemId = now.catalogItemId();
    String catalogItemName = now.catalogItemName();
    Integer weightG = now.weightG();
    boolean estimated = now.weightEstimated();
    ConditionValues conditions = now.conditions();
    boolean sameCatalogItem =
        chosen.map(c -> Objects.equals(c.catalogItemId(), now.catalogItemId())).orElse(true);
    if (!name.equals(now.name()) || !sameCatalogItem) {
      Optional<CatalogMatch> match = chosen.isPresent() ? chosen : catalog.match(name);
      catalogItemId = match.map(CatalogMatch::catalogItemId).orElse(null);
      catalogItemName = match.map(CatalogMatch::name).orElse(null);
      if (catalogItemId == null || !catalogItemId.equals(now.catalogItemId())) {
        conditions = null;
      }
      if (weightG == null || estimated) {
        weightG = match.map(CatalogMatch::defaultWeightG).orElse(null);
        estimated = weightG != null;
      }
    }
    if (in.weightG() != null) {
      weightG = in.weightG();
      estimated = false;
    }
    if (in.conditions() != null) {
      conditions = in.conditions().orNull();
    }
    return new FavoriteItem(
        now.id(),
        name,
        catalogItemId,
        catalogItemName,
        in.quantity() != null ? in.quantity() : now.quantity(),
        weightG,
        estimated,
        in.changesLocation() ? in.location() : now.location(),
        conditions,
        now.version());
  }

  /** 저장 목록에 직접 둔 짐은 추천에서 뺀 것이 아니다(F-02-08). */
  private void clearExclusion(long userId, String key) {
    jdbc.sql("delete from recommendation_exclusion where user_id = :user and identity_key = :key")
        .param("user", userId)
        .param("key", key)
        .update();
  }

  private void requireNoOther(long userId, long id, String key) {
    boolean taken =
        jdbc.sql(
                """
                select exists (select 1 from favorite_item
                               where user_id = :user and identity_key = :key and id <> :id)
                """)
            .param("user", userId)
            .param("key", key)
            .param("id", id)
            .query(Boolean.class)
            .single();
    if (taken) {
      throw ApiException.withMessage(ErrorCode.INVALID_INPUT, "이미 자주 챙기는 짐에 있어요.");
    }
  }

  /** 없거나 남의 것이면 404 ITEM_NOT_FOUND. */
  FavoriteItem find(long userId, long id) {
    return jdbc.sql(SELECT + " and f.id = :id")
        .param("user", userId)
        .param("id", id)
        .query((rs, i) -> item(rs))
        .optional()
        .orElseThrow(() -> ApiException.of(ErrorCode.ITEM_NOT_FOUND));
  }

  private Optional<CatalogMatch> chosen(long catalogItemId) {
    Optional<CatalogMatch> match = catalog.byId(catalogItemId);
    if (match.isEmpty()) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    return match;
  }

  /** 짐 이름 규칙에 더해, 정규화하면 비는 이름(특수 공백만)과 PostgreSQL이 받지 않는 NUL을 거른다. */
  private static String validName(String name) {
    String valid = ItemService.validName(name);
    if (valid.indexOf('\0') >= 0 || CatalogNames.normalize(valid).isEmpty()) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    return valid;
  }

  private static String text(ItemLocation location) {
    return location == null ? null : location.name();
  }

  private String text(ConditionValues conditions) {
    return conditions == null ? null : json.writeValueAsString(conditions);
  }

  private FavoriteItem item(ResultSet rs) throws SQLException {
    String location = rs.getString("location");
    String conditions = rs.getString("conditions");
    return new FavoriteItem(
        rs.getLong("id"),
        rs.getString("name"),
        rs.getObject("catalog_item_id", Long.class),
        rs.getString("catalog_item_name"),
        rs.getInt("quantity"),
        rs.getObject("weight_g", Integer.class),
        rs.getBoolean("weight_estimated"),
        location == null ? null : ItemLocation.valueOf(location),
        conditions == null ? null : json.readValue(conditions, ConditionValues.class),
        rs.getLong("version"));
  }
}
