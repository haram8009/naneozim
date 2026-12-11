package com.naneozim.view.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.item.application.OwnItem;
import com.naneozim.item.domain.SharedItem;
import com.naneozim.member.application.Membership;
import jakarta.persistence.EntityManager;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 다른 멤버의 짐을 보는 사람 기준으로 조립한다(ADR 0004). 비공개 짐은 쿼리에서 무게 합계(항목 무게 × 수량)만 가져와 이름·수량·물품별 무게가 메모리에도 올라오지
 * 않는다(NT18). 자기 memberId도 같은 규칙이다(log 12/11 다른 멤버의 짐 · 없는 멤버).
 */
@Service
public class MemberItemsAssembler {

  private final Membership membership;
  private final JdbcClient jdbc;
  private final EntityManager em;

  MemberItemsAssembler(Membership membership, JdbcClient jdbc, EntityManager em) {
    this.membership = membership;
    this.jdbc = jdbc;
    this.em = em;
  }

  /**
   * 멤버가 아닌 방은 404 TRIP_NOT_FOUND, 그 방의 나가지 않은 멤버가 아닌 memberId는 404 NOT_FOUND. 여러 쿼리를 한 스냅샷에서 읽어 공개를
   * 바꾸는 중에도 같은 짐이 공개 목록과 비공개 합계에 함께 잡히지 않게 한다.
   */
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public MemberItems assemble(long tripId, long userId, long memberId) {
    membership.requireMemberId(tripId, userId);
    if (!membership.isActiveMember(memberId, tripId)) {
      throw ApiException.of(ErrorCode.NOT_FOUND);
    }
    Progress progress = progress(tripId, memberId);
    return new MemberItems(
        sharedItems(tripId, memberId),
        visibleItems(tripId, memberId),
        privateWeightG(tripId, memberId),
        uncheckedRequiredItemNames(tripId, memberId),
        progress.checkedCount(),
        progress.totalCount(),
        confirmed(memberId));
  }

  /** 그 멤버가 가져가는 공용 짐. 공용 짐의 체크는 모두에게 공개한다(log 12/09 공용 짐 체크 공개). */
  private List<OwnItem> sharedItems(long tripId, long memberId) {
    return em.createQuery(
            "select s from SharedItem s where s.tripId = :tripId and s.assigneeMemberId = :memberId"
                + " order by s.id",
            SharedItem.class)
        .setParameter("tripId", tripId)
        .setParameter("memberId", memberId)
        .getResultStream()
        .map(s -> new OwnItem(s, s.getValues()))
        .toList();
  }

  private List<MemberItems.Visible> visibleItems(long tripId, long memberId) {
    return jdbc.sql(
            """
            select name, quantity, weight_g from item
            where trip_id = :tripId and category = 'PERSONAL'
              and owner_member_id = :memberId and visible
            order by id
            """)
        .param("tripId", tripId)
        .param("memberId", memberId)
        .query(
            (rs, i) ->
                new MemberItems.Visible(
                    rs.getString("name"),
                    rs.getInt("quantity"),
                    rs.getObject("weight_g", Integer.class)))
        .list();
  }

  /** 비공개 짐은 합계만. 무게가 없는 짐은 0으로 센다. */
  private int privateWeightG(long tripId, long memberId) {
    return jdbc.sql(
            """
            select coalesce(sum(weight_g::bigint * quantity), 0)::int from item
            where trip_id = :tripId and category = 'PERSONAL'
              and owner_member_id = :memberId and not visible
            """)
        .param("tripId", tripId)
        .param("memberId", memberId)
        .query(Integer.class)
        .single();
  }

  private List<String> uncheckedRequiredItemNames(long tripId, long memberId) {
    return jdbc.sql(
            """
            select i.name from required_item_state s join item i on i.id = s.item_id
            where s.trip_id = :tripId and s.member_id = :memberId and not s.checked
            order by i.id
            """)
        .param("tripId", tripId)
        .param("memberId", memberId)
        .query(String.class)
        .list();
  }

  /** 분모는 그 멤버가 가져가는 공용 짐, 개인 짐, 필수 짐(그 멤버의 값) 전체다(S8). */
  private Progress progress(long tripId, long memberId) {
    return jdbc.sql(
            """
            select count(*) filter (where checked) as checked_count, count(*) as total_count
            from (
              select checked from item
              where trip_id = :tripId
                and ((category = 'SHARED' and assignee_member_id = :memberId)
                  or (category = 'PERSONAL' and owner_member_id = :memberId))
              union all
              select checked from required_item_state
              where trip_id = :tripId and member_id = :memberId
            ) mine
            """)
        .param("tripId", tripId)
        .param("memberId", memberId)
        .query((rs, i) -> new Progress(rs.getInt("checked_count"), rs.getInt("total_count")))
        .single();
  }

  private boolean confirmed(long memberId) {
    return jdbc.sql("select confirmed_at is not null from member where id = :id")
        .param("id", memberId)
        .query(Boolean.class)
        .single();
  }

  private record Progress(int checkedCount, int totalCount) {}
}
