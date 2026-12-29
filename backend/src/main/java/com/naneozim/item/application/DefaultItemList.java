package com.naneozim.item.application;

import com.naneozim.item.domain.ItemCategory;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 기본 목록 만들기(S5, NT14). 노선과 박 수로 기본 목록 틀(packing_template)을 골라 짐을 만든다. 방 만들기(#22)와 참여(#24)가 부른다.
 *
 * <p>수량은 base + 박당 × 박 수이고 0이면 만들지 않는다(당일치기). 무게는 품목의 예상 무게, 위치는 위탁이다. 위탁 허용량이 0이면 기내(#28), 위험 품목이면
 * 위치를 비우는 것(#30)은 뒤 이슈에서 덧붙인다.
 */
@Service
public class DefaultItemList {

  /** 이 방의 노선과 박 수에 맞는 틀. :category로 분류를 고른다. 12/18에는 숙소 유형별 틀을 쓰지 않는다(log 12/02 숙소 유형 입력). */
  private static final String TEMPLATE =
      """
      from packing_template t
      join catalog_item c on c.id = t.catalog_item_id
      join trip tr on tr.id = :tripId
      where t.category = :category
        and (t.route is null or t.route = tr.route)
        and t.lodging_type is null
        and t.base_quantity + t.per_night_quantity * (tr.end_date - tr.start_date) > 0
      """;

  private final JdbcClient jdbc;

  DefaultItemList(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** 방을 만들 때: 공용 짐과 필수 짐은 방에 하나씩, 방장에게는 필수 짐 값과 개인 짐. */
  @Transactional
  public void createForTrip(long tripId, long hostMemberId) {
    jdbc.sql(
            """
            insert into item (trip_id, category, name, catalog_item_id, quantity, weight_g,
                              weight_estimated, weight_source, location, needs_purchase, checked, version,
                              created_at, updated_at)
            select :tripId, 'SHARED', c.name, c.id,
                   t.base_quantity + t.per_night_quantity * (tr.end_date - tr.start_date),
                   c.default_weight_g, true, 'CATALOG',
            """
                + PackingDefaults.sharedLocationSql("c.id", "null")
                + ", false, false, 0, now(), now()\n"
                + TEMPLATE
                + " order by t.sort_order")
        .param("tripId", tripId)
        .param("category", "SHARED")
        .update();
    jdbc.sql(
            """
            insert into item (trip_id, category, name, catalog_item_id, version, created_at, updated_at)
            select :tripId, 'REQUIRED', c.name, c.id, 0, now(), now()
            """
                + TEMPLATE
                + " order by t.sort_order")
        .param("tripId", tripId)
        .param("category", "REQUIRED")
        .update();
    createForNewMember(tripId, hostMemberId);
  }

  /** 처음 짐 고르기에서 고른 공용·필수 짐 한 줄. 수량은 공용 짐에만 쓴다(필수 짐 수량은 멤버마다의 값). */
  public record ChosenItem(long catalogItemId, ItemCategory category, int quantity) {
    public ChosenItem {
      if (category == ItemCategory.PERSONAL) {
        throw new IllegalArgumentException("방 만들기에서는 공용·필수 짐만 고른다");
      }
    }
  }

  /**
   * 처음 짐을 골라 방을 만들 때(api.md POST /trips 덧붙임): 고른 공용·필수 짐을 받은 순서로 만들고, 방장에게는 필수 짐 값만 만든다. 개인 짐은 방장이
   * 방을 만든 뒤 고른다. 방 만들기 트랜잭션 안에서만 부른다.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void createChosenForTrip(long tripId, long hostMemberId, List<ChosenItem> chosen) {
    for (ChosenItem item : chosen) {
      if (item.category() == ItemCategory.SHARED) {
        jdbc.sql(
                """
                insert into item (trip_id, category, name, catalog_item_id, quantity, weight_g,
                                  weight_estimated, weight_source, location, needs_purchase, checked, version,
                                  created_at, updated_at)
                select :tripId, 'SHARED', c.name, c.id, :quantity, c.default_weight_g, true, 'CATALOG',
                """
                    + PackingDefaults.sharedLocationSql("c.id", "null")
                    + """
                    , false, false, 0, now(), now()
                from catalog_item c where c.id = :catalogItemId
                """)
            .param("tripId", tripId)
            .param("quantity", item.quantity())
            .param("catalogItemId", item.catalogItemId())
            .update();
      } else {
        jdbc.sql(
                """
                insert into item (trip_id, category, name, catalog_item_id, version, created_at,
                                  updated_at)
                select :tripId, 'REQUIRED', c.name, c.id, 0, now(), now()
                from catalog_item c where c.id = :catalogItemId
                """)
            .param("tripId", tripId)
            .param("catalogItemId", item.catalogItemId())
            .update();
      }
    }
    createRequiredStates(tripId, hostMemberId);
  }

  /**
   * 기본 목록 전부로 방을 만든 방장에게: 모든 필수 짐의 값과 개인 짐 기본 목록. 참여한 멤버는 필수 짐 값만 만들고({@link
   * #createRequiredStates}) 개인 짐은 {@link #createChosenPersonal}로 고른다. 트랜잭션 안에서만 부른다(값 행을 만들 때 trip
   * 행을 잠근다).
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void createForNewMember(long tripId, long memberId) {
    createRequiredStates(tripId, memberId);
    jdbc.sql(
            """
            insert into item (trip_id, category, name, catalog_item_id, owner_member_id, quantity,
                              weight_g, weight_estimated, weight_source, location, visible, checked, version,
                              created_at, updated_at)
            select :tripId, 'PERSONAL', c.name, c.id, :memberId,
                   t.base_quantity + t.per_night_quantity * (tr.end_date - tr.start_date),
                   c.default_weight_g, true, 'CATALOG',
            """
                + PackingDefaults.ownLocationSql("c.id", ":memberId")
                + ", false, false, 0, now(), now()\n"
                + TEMPLATE
                + " order by t.sort_order")
        .param("tripId", tripId)
        .param("memberId", memberId)
        .param("category", "PERSONAL")
        .update();
  }

  /** 처음 개인 짐 고르기에서 고른 개인 짐 한 줄. */
  public record ChosenPersonalItem(long catalogItemId, int quantity, String source) {}

  /**
   * 처음 개인 짐을 고를 때(api.md POST /trips/{t}/me/initial-items): 고른 짐을 받은 순서로 그 멤버의 개인 짐으로 만든다. 비공개·체크 안
   * 됨이고 무게·위치는 기본 목록과 같다. 트랜잭션 안에서만 부른다.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void createChosenPersonal(long tripId, long memberId, List<ChosenPersonalItem> chosen) {
    for (ChosenPersonalItem item : chosen) {
      jdbc.sql(
              """
              insert into item (trip_id, category, name, catalog_item_id, owner_member_id, quantity,
                                weight_g, weight_estimated, weight_source, location, visible, checked, version,
                                created_at, updated_at, registration_source)
              select :tripId, 'PERSONAL', c.name, c.id, :memberId, :quantity, c.default_weight_g, true, 'CATALOG',
              """
                  + PackingDefaults.ownLocationSql("c.id", ":memberId")
                  + """
                  , false, false, 0, now(), now(), :source
              from catalog_item c where c.id = :catalogItemId
              """)
          .param("tripId", tripId)
          .param("memberId", memberId)
          .param("source", item.source())
          .param("quantity", item.quantity())
          .param("catalogItemId", item.catalogItemId())
          .update();
    }
  }

  /**
   * 그 멤버에게 이 방 모든 필수 짐의 값 행을 만든다. 이미 있는 행과 체크는 덮어쓰지 않는다(data-model required_item_state). 새 값은 수량 1,
   * 품목의 예상 무게(품목이 없으면 비움), 기본 위치, 체크 안 함. 트랜잭션 안에서만 부르고, 필수 짐 추가와 겹치지 않게 trip 행을 잠근다.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void createRequiredStates(long tripId, long memberId) {
    // 필수 짐 추가와 같은 trip 행 잠금으로 순서를 정한다. 잠그지 않으면 서로의 커밋 전 행을 못 봐 값 행이 빠진다
    jdbc.sql("select id from trip where id = :tripId for update")
        .param("tripId", tripId)
        .query(Long.class)
        .single();
    jdbc.sql(
            """
            insert into required_item_state (item_id, member_id, trip_id, quantity, weight_g,
                                             weight_estimated, weight_source, location, checked, updated_at)
            select i.id, :memberId, i.trip_id, 1, c.default_weight_g, c.id is not null,
                   case when c.id is not null then 'CATALOG' end,
            """
                + PackingDefaults.ownLocationSql("c.id", ":memberId")
                + """
                   , false, now()
            from item i
            left join catalog_item c on c.id = i.catalog_item_id
            where i.trip_id = :tripId and i.category = 'REQUIRED'
            on conflict (item_id, member_id) do nothing
            """)
        .param("tripId", tripId)
        .param("memberId", memberId)
        .update();
  }
}
