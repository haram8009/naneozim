package com.naneozim.favorite.application;

import com.naneozim.item.domain.ItemLocation;
import java.util.List;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 짐 고르기에 보일 자주 챙기는 짐과, 그 여행에 이미 등록한 짐(S28 #451, F-02-06). 본인의 저장 목록과 본인의 개인 짐만 읽는다. */
@Service
public class FavoriteSuggestions {

  private final JdbcClient jdbc;

  FavoriteSuggestions(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** 저장한 짐 한 줄. catalogItemId는 품목과 맞지 않으면, location은 정하지 않았으면 null. */
  public record Suggestion(
      long favoriteId,
      Long catalogItemId,
      String name,
      int quantity,
      ItemLocation location,
      boolean restricted,
      boolean alreadyAdded) {}

  /**
   * 여행 수가 많은 것 → 최근에 등록한 것 → 이름 순서. 여행 수는 반복 추천(ItemRecommendations)처럼 지금 멤버인 열린 실제 방에서 세되, 사용 통계라
   * 저장 목록으로 추가한 것도 센다(PRD 4장 5번). 자동으로 담긴 기본 짐은 세지 않는다.
   */
  @Transactional(readOnly = true)
  public List<Suggestion> list(long userId, long memberId) {
    return jdbc.sql(
            """
            with used as (
              select favorite_key(i.catalog_item_id, i.name) as k,
                count(distinct i.trip_id) as trips, max(i.created_at) as last_used
              from member m
              join trip t on t.id = m.trip_id
              join item i on i.owner_member_id = m.id
              where m.user_id = :user and m.left_at is null and t.closed_at is null
                and t.beta_cohort = 'REAL'
                and i.registration_source in
                  ('DIRECT', 'SUGGESTED', 'DEFAULT_DIRECT', 'PHOTO', 'FAVORITE')
              group by 1
            )
            select f.id, f.catalog_item_id, f.name, f.quantity, f.location,
              coalesce(c.restricted, false) as restricted,
              exists (select from item i where i.owner_member_id = :member
                      and favorite_key(i.catalog_item_id, i.name) = f.identity_key) as added
            from favorite_item f
            left join catalog_item c on c.id = f.catalog_item_id
            left join used u on u.k = f.identity_key
            where f.user_id = :user
            order by coalesce(u.trips, 0) desc, u.last_used desc nulls last, f.name collate "C", f.id
            """)
        .param("user", userId)
        .param("member", memberId)
        .query(
            (rs, n) -> {
              String location = rs.getString("location");
              return new Suggestion(
                  rs.getLong("id"),
                  rs.getObject("catalog_item_id", Long.class),
                  rs.getString("name"),
                  rs.getInt("quantity"),
                  location == null ? null : ItemLocation.valueOf(location),
                  rs.getBoolean("restricted"),
                  rs.getBoolean("added"));
            })
        .list();
  }

  /** 그 멤버의 개인 짐에 있는 품목. */
  @Transactional(readOnly = true)
  public Set<Long> addedCatalogItems(long memberId) {
    return Set.copyOf(
        jdbc.sql(
                """
                select distinct catalog_item_id from item
                where owner_member_id = :member and catalog_item_id is not null
                """)
            .param("member", memberId)
            .query(Long.class)
            .list());
  }
}
