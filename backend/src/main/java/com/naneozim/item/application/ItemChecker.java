package com.naneozim.item.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.item.domain.Item;
import com.naneozim.item.domain.ItemRepository;
import com.naneozim.item.domain.PackingValues;
import com.naneozim.item.domain.PersonalItem;
import com.naneozim.item.domain.RequiredItemState;
import com.naneozim.item.domain.RequiredItemStateRepository;
import com.naneozim.item.domain.SharedItem;
import com.naneozim.member.application.Membership;
import java.util.function.Function;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 짐 체크(api.md 짐 check, S8). 개인 짐은 주인만(남의 것은 없는 짐과 같은 404, NT37), 필수 짐은 부른 사람의 값만 바꾼다. 둘 다 version을
 * 올리지 않는다(log 12/11). 공용 짐은 여기서 잠근 행 그대로 SharedItemAssigner가 같은 트랜잭션에서 체크한다(S6). 체크는 확정을 풀지
 * 않는다(S19).
 */
@Service
public class ItemChecker {

  private final ItemRepository items;
  private final RequiredItemStateRepository states;
  private final Membership membership;
  private final JdbcClient jdbc;
  private final SharedItemAssigner assigner;
  private final ItemLocks locks;

  ItemChecker(
      ItemRepository items,
      RequiredItemStateRepository states,
      Membership membership,
      JdbcClient jdbc,
      SharedItemAssigner assigner,
      ItemLocks locks) {
    this.items = items;
    this.states = states;
    this.membership = membership;
    this.jdbc = jdbc;
    this.assigner = assigner;
    this.locks = locks;
  }

  @Transactional
  public OwnItem check(
      long tripId,
      long userId,
      long itemId,
      boolean checked,
      Long version,
      Function<OwnItem, Record> view) {
    long me = membership.requireMemberId(tripId, userId);
    // ItemUpdater도 같은 행을 먼저 잠근다. 그래서 수정이 checked를 옛 값으로 덮어쓰지 않는다(개인 짐 체크는 version을 올리지 않는다)
    locks.lock(tripId, itemId, me, null);
    Item item =
        items
            .findVisible(itemId, tripId, me)
            .orElseThrow(() -> ApiException.of(ErrorCode.ITEM_NOT_FOUND));
    if (item instanceof SharedItem shared) {
      return assigner.checkLocked(shared, me, checked, version, view);
    }
    // 개인·필수 짐은 짐 행 뒤에 부른 사람을 잠근다(ItemLocks). 나가기나 탈퇴를 기다렸다면 없는 방과 같은 404다(#470, #484)
    if (!membership.lockActiveMember(me, tripId)) {
      throw ApiException.of(ErrorCode.TRIP_NOT_FOUND);
    }
    if (item instanceof PersonalItem personal) {
      // 엔티티를 바꾸면 @Version이 오른다. 체크는 version을 올리지 않으니 checked만 SQL로 바꾼다(log 12/11 개인 짐 체크)
      jdbc.sql("update item set checked = :checked, updated_at = now() where id = :id")
          .param("checked", checked)
          .param("id", itemId)
          .update();
      return new OwnItem(personal, withChecked(personal.getValues(), checked));
    }
    RequiredItemState mine =
        states
            .findById(new RequiredItemState.Key(item.getId(), me))
            .orElseThrow(() -> ApiException.of(ErrorCode.ITEM_NOT_FOUND));
    mine.changeValues(withChecked(mine.getValues(), checked));
    return new OwnItem(item, mine.getValues());
  }

  private static PackingValues withChecked(PackingValues v, boolean checked) {
    return new PackingValues(v.quantity(), v.weightG(), v.weightEstimated(), v.location(), checked);
  }
}
