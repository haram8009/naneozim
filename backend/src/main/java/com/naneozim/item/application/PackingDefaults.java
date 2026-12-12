package com.naneozim.item.application;

import com.naneozim.item.domain.ItemLocation;
import java.sql.Types;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * 짐의 기본 위치와 확정 풀기(data-model item·required_item_state, S19). 기본 위치는 위험 품목이면 비우고(직접 골라야 확정), 위탁 허용량이
 * 0kg이면 기내, 그 밖에는 위탁이다(NT68). 부르는 쪽의 트랜잭션 안에서 쓴다.
 */
@Component
class PackingDefaults {

  private final JdbcClient jdbc;

  PackingDefaults(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** 기본 위치 SQL 식. catalog는 품목 ID 열, member는 챙기는 멤버 ID 열(미정인 공용 짐은 "null"). */
  static String locationSql(String catalog, String member) {
    return """
        (case when exists (select 1 from carriage_rule r where r.catalog_item_id = %s) then null
              when exists (select 1 from member_baggage b where b.member_id = %s
                           and not b.no_flight and b.checked_allowance_g = 0) then 'CABIN'
              else 'CHECKED' end)"""
        .formatted(catalog, member);
  }

  /** 그 멤버(null이면 미정인 공용 짐)가 챙기는 그 품목(null이면 품목 없음)의 기본 위치. null이면 위험 품목이라 비운다. */
  ItemLocation location(Long memberId, Long catalogItemId) {
    String location =
        jdbc.sql("select " + locationSql(":catalog", ":member"))
            .param("catalog", catalogItemId, Types.BIGINT)
            .param("member", memberId, Types.BIGINT)
            .query((rs, i) -> rs.getString(1))
            .list()
            .getFirst();
    return location == null ? null : ItemLocation.valueOf(location);
  }

  /** 그 멤버의 확정을 푼다(S19 본인의 짐·수량·무게·위치 변경). */
  void release(long memberId) {
    jdbc.sql("update member set confirmed_at = null where id = :id").param("id", memberId).update();
  }

  /** 여행방 모두의 확정을 푼다(필수 짐 추가, 개인→필수, NT25). */
  void releaseAll(long tripId) {
    jdbc.sql("update member set confirmed_at = null where trip_id = :trip")
        .param("trip", tripId)
        .update();
  }
}
