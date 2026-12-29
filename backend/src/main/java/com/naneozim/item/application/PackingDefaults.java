package com.naneozim.item.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.item.domain.ItemLocation;
import java.sql.Types;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * 짐의 기본 위치와 확정 풀기(data-model item·required_item_state, S19). 기본 위치는 위험 품목이면 비우고(직접 골라야 확정), 품목에 정한
 * 위치가 있으면 그 위치(여권은 몸에 지님, #795), 위탁 허용량이 0kg이면 기내, 그 밖에는 위탁이다(NT68). 공용 짐은 몸에 지닐 수 없어 품목에 정한 위치를 쓰지
 * 않는다. 부르는 쪽의 트랜잭션 안에서 쓴다.
 */
@Component
public class PackingDefaults {

  private final JdbcClient jdbc;

  private final ApplicationEventPublisher events;

  PackingDefaults(JdbcClient jdbc, ApplicationEventPublisher events) {
    this.events = events;
    this.jdbc = jdbc;
  }

  /** 그 멤버(null이면 미정이라 아무도 없음)의 목록을 커밋 직전에 다시 검사하게 한다. 멤버 행은 이미 쓰기 잠금으로 잡고 있어야 한다. */
  void recheck(long tripId, Long memberId) {
    if (memberId != null) {
      events.publishEvent(new BagChanged(tripId, memberId));
    }
  }

  /** 개인·필수 짐의 기본 위치 SQL 식. catalog는 품목 ID 열, member는 챙기는 멤버 ID 열. */
  static String ownLocationSql(String catalog, String member) {
    return """
        coalesce((select ci.default_location from catalog_item ci
                  where ci.id = %s and not ci.restricted), %s)"""
        .formatted(catalog, sharedLocationSql(catalog, member));
  }

  /** 공용 짐의 기본 위치 SQL 식. catalog는 품목 ID 열, member는 담당자 ID 열(미정이면 "null"). */
  static String sharedLocationSql(String catalog, String member) {
    return """
        (case when exists (select 1 from catalog_item ci where ci.id = %s and ci.restricted) then null
              when exists (select 1 from member_baggage b where b.member_id = %s
                           and not b.no_flight and b.checked_allowance_g = 0) then 'CABIN'
              else 'CHECKED' end)"""
        .formatted(catalog, member);
  }

  /** 그 멤버의 개인·필수 짐인 그 품목(null이면 품목 없음)의 기본 위치. null이면 위험 품목이라 비운다. */
  public ItemLocation ownLocation(long memberId, Long catalogItemId) {
    return location(ownLocationSql(":catalog", ":member"), memberId, catalogItemId);
  }

  /**
   * {@link #ownLocation}을 여러 품목(null이면 품목 없음)에 한 번에 묻는다. 저장 전에 미리 보일 때 쓴다(#801). 값이 null이면 위험 품목이라
   * 비운다.
   */
  public Map<Long, ItemLocation> ownLocations(long memberId, Collection<Long> catalogItemIds) {
    Map<Long, ItemLocation> result = new HashMap<>();
    jdbc.sql(
            "select c.id, "
                + ownLocationSql("c.id", ":member")
                + " as location from unnest(cast(:catalogs as bigint[])) c(id)")
        .param("member", memberId)
        .param("catalogs", catalogItemIds.stream().distinct().toArray(Long[]::new))
        .query(
            rs -> {
              String location = rs.getString("location");
              result.put(
                  rs.getObject("id", Long.class),
                  location == null ? null : ItemLocation.valueOf(location));
            });
    return result;
  }

  /** 그 담당자(null이면 미정)가 챙기는 공용 짐인 그 품목(null이면 품목 없음)의 기본 위치. null이면 위험 품목이라 비운다. */
  ItemLocation sharedLocation(Long memberId, Long catalogItemId) {
    return location(sharedLocationSql(":catalog", ":member"), memberId, catalogItemId);
  }

  private ItemLocation location(String sql, Long memberId, Long catalogItemId) {
    String location =
        jdbc.sql("select " + sql)
            .param("catalog", catalogItemId, Types.BIGINT)
            .param("member", memberId, Types.BIGINT)
            .query((rs, i) -> rs.getString(1))
            .list()
            .getFirst();
    return location == null ? null : ItemLocation.valueOf(location);
  }

  /**
   * 그 멤버의 확정을 풀고 커밋할 때까지 나가지 못하게 한다. 그 사이 나갔으면 없는 방과 같은 404(#467). 나가기의 trip 잠금(FOR NO KEY UPDATE)은
   * 짐 추가의 FOR KEY SHARE를 막지 않으므로, 나가기와 함께 고치는 멤버 행에서 차례를 정하고 다시 본다.
   */
  void releaseActive(long memberId) {
    int active =
        jdbc.sql("update member set confirmed_at = null where id = :id and left_at is null")
            .param("id", memberId)
            .update();
    if (active == 0) {
      throw ApiException.of(ErrorCode.TRIP_NOT_FOUND);
    }
  }

  /**
   * 자기 필수 짐 값을 고치기 전에 멤버 행을 잠그고 나가지 않았는지 본다(#470). 탈퇴가 그 사이 값을 지우면 없는 행을 고치게 되어 500이 된다. 확정을 풀 때 다시
   * 잠그므로 처음부터 같은 세기로 잠근다(FOR SHARE로 잠갔다가 올리면 같은 멤버의 두 수정이 교착한다).
   */
  void lockActive(long memberId) {
    jdbc.sql("select id from member where id = :id and left_at is null for no key update")
        .param("id", memberId)
        .query(Long.class)
        .optional()
        .orElseThrow(() -> ApiException.of(ErrorCode.TRIP_NOT_FOUND));
  }

  /** 그 멤버의 확정을 푼다(S19 본인의 짐·수량·무게·위치 변경). */
  void release(long memberId) {
    jdbc.sql("update member set confirmed_at = null where id = :id").param("id", memberId).update();
  }
}
