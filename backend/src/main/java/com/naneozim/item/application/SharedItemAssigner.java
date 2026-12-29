package com.naneozim.item.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.item.domain.Item;
import com.naneozim.item.domain.ItemRepository;
import com.naneozim.item.domain.SharedItem;
import com.naneozim.member.application.Membership;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 공용 짐 담당자 정하기와 공용 짐 체크(api.md 담당·구매, S6). 짐 행을 잠근 뒤 version을 비교해 담당자가 늘 한 명이게 하고(NT33, NT76,
 * NT77), 경쟁에서 진 사람은 409와 latest를 받는다. 남의 개인 짐은 version을 보기 전에 404로 거르고(ADR 0004, 체크는 ItemChecker가
 * 거른다), 담당자가 아닌 사람의 체크(403)는 version 비교 뒤에 둔다. 확정 다시 계산은 #30에서 덧붙인다.
 */
@Service
public class SharedItemAssigner {

  private final ItemRepository items;
  private final Membership membership;
  private final JdbcClient jdbc;
  private final PackingDefaults defaults;
  private final PurchaseExpenses purchases;
  private final ItemLocks locks;

  SharedItemAssigner(
      ItemRepository items,
      Membership membership,
      JdbcClient jdbc,
      PackingDefaults defaults,
      PurchaseExpenses purchases,
      ItemLocks locks) {
    this.items = items;
    this.membership = membership;
    this.jdbc = jdbc;
    this.defaults = defaults;
    this.purchases = purchases;
    this.locks = locks;
  }

  /** 누구나 누구든 담당자로 정하거나(null이면 미정) 바꾼다. 지금 담당자와 같은 사람이면 version과 관계없이 그대로 돌려준다. */
  @Transactional
  public OwnItem assign(
      long tripId,
      long userId,
      long itemId,
      Long assignee,
      long version,
      Function<OwnItem, ? extends Record> view) {
    long me = membership.requireMemberId(tripId, userId);
    locks.lockToChange(tripId, itemId, me, assignee);
    Item found =
        items
            .findVisible(itemId, tripId, me)
            .orElseThrow(() -> ApiException.of(ErrorCode.ITEM_NOT_FOUND));
    if (!(found instanceof SharedItem item)) {
      throw ApiException.withMessage(ErrorCode.INVALID_INPUT, "공용 짐에서만 할 수 있어요.");
    }
    if (Objects.equals(assignee, item.getAssigneeMemberId())) {
      return own(item, me);
    }
    if (assignee != null && !membership.lockActiveMember(assignee, tripId)) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    requireVersion(item, version, me, view);
    Long before = item.getAssigneeMemberId();
    item.assign(assignee, defaults.sharedLocation(assignee, item.getCatalogItemId()));
    items.flush();
    // 짐이 빠진 옛 담당자도 확인한 경고가 바뀔 수 있다(#667)
    defaults.recheck(tripId, before);
    defaults.recheck(tripId, assignee);
    return own(item, me);
  }

  /**
   * 공용 짐 체크. 담당자만 체크하고, 미정인 짐을 체크하면 체크한 사람이 담당자가 된다(log 12/03 담당 없는 공용 짐의 체크). 미정인 짐의 체크 해제는 바꾸지
   * 않는다. 체크 주소는 ItemChecker 하나이고, 그 트랜잭션에서 부른 사람과 짐 행을 잠근 뒤 부른다(ItemLocks).
   */
  @Transactional(propagation = Propagation.MANDATORY)
  OwnItem checkLocked(
      SharedItem item,
      long me,
      boolean checked,
      Long version,
      Function<OwnItem, ? extends Record> view) {
    if (version == null) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    requireVersion(item, version, me, view);
    Long assignee = item.getAssigneeMemberId();
    if (assignee == null) {
      if (!checked) {
        return own(item, me);
      }
      item.assign(me, defaults.sharedLocation(me, item.getCatalogItemId()));
    } else if (assignee != me) {
      throw ApiException.withMessage(ErrorCode.FORBIDDEN, "가져가는 사람만 체크할 수 있어요.");
    }
    item.check(checked);
    if (assignee == null) defaults.recheck(item.getTripId(), me);
    items.flush();
    return own(item, me);
  }

  /** 나가는 멤버가 맡은 공용 짐을 미정으로 돌린다(S22). 체크도 풀린다. 나가기 트랜잭션이 멤버 행을 고친 뒤 부른다. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void unassignAll(long tripId, long memberId) {
    List<Long> ids =
        jdbc.sql(
                """
                select id from item where trip_id = :tripId and assignee_member_id = :member
                order by id for no key update
                """)
            .param("tripId", tripId)
            .param("member", memberId)
            .query(Long.class)
            .list();
    for (Item item : items.findAllById(ids)) {
      if (item instanceof SharedItem shared) {
        shared.assign(null, defaults.sharedLocation(null, shared.getCatalogItemId()));
      }
    }
    items.flush();
  }

  /** 담당자가 있으면 "담당자가 {이름}(으)로 먼저 정해졌어요."(조사는 이름의 끝 글자로 맞춘다), 없으면 "다른 멤버가 먼저 바꿨어요." */
  static String conflictMessage(String assigneeName) {
    if (assigneeName == null || assigneeName.isEmpty()) {
      return "다른 멤버가 먼저 바꿨어요.";
    }
    return "담당자가 " + assigneeName + particleRo(assigneeName) + " 먼저 정해졌어요.";
  }

  /** 받침이 없거나 ㄹ 받침이면 '로', 그 밖의 받침이면 '으로'. 한글로 끝나지 않으면 '(으)로'. */
  private static String particleRo(String name) {
    char last = name.charAt(name.length() - 1);
    if (last < '가' || last > '힣') {
      return "(으)로";
    }
    int coda = (last - '가') % 28;
    return coda == 0 || coda == 8 ? "로" : "으로";
  }

  /** 담당자가 부른 사람 자신이면 '먼저 정해졌다'가 맞지 않으니 이름 없는 message를 쓴다. */
  private void requireVersion(
      SharedItem item, long version, long me, Function<OwnItem, ? extends Record> view) {
    if (item.getVersion() == version) {
      return;
    }
    String name =
        item.getAssigneeMemberId() == null || item.getAssigneeMemberId() == me
            ? null
            : jdbc.sql("select name from member where id = :id")
                .param("id", item.getAssigneeMemberId())
                .query(String.class)
                .single();
    throw ApiException.conflict(
        ErrorCode.SHARED_ITEM_ASSIGNEE_CONFLICT, conflictMessage(name), view.apply(own(item, me)));
  }

  private OwnItem own(SharedItem item, long me) {
    return purchases.attach(new OwnItem(item, item.getValues()), me);
  }
}
