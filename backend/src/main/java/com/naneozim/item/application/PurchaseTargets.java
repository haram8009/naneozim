package com.naneozim.item.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.item.domain.ItemRepository;
import com.naneozim.item.domain.SharedItem;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** '샀어요'의 대상 공용 짐(S21). 지출 등록이 부른다. */
@Service
public class PurchaseTargets {

  private final ItemRepository items;
  private final JdbcClient jdbc;

  PurchaseTargets(ItemRepository items, JdbcClient jdbc) {
    this.items = items;
    this.jdbc = jdbc;
  }

  /**
   * 짐 행을 잠근다. '새로 사야 해요' 해제(PATCH)와 같은 잠금이라 둘이 동시에 와도 하나씩 처리되고(NT64), 짐 삭제(FOR UPDATE)도 기다린다. 볼 수
   * 없는 짐은 404, 공용 짐이 아니면 400.
   */
  @Transactional
  public SharedItem lock(long tripId, long me, long itemId) {
    jdbc.sql("select id from item where id = :id and trip_id = :tripId for no key update")
        .param("id", itemId)
        .param("tripId", tripId)
        .query(Long.class)
        .optional();
    return switch (items.findVisible(itemId, tripId, me).orElse(null)) {
      case null -> throw ApiException.of(ErrorCode.ITEM_NOT_FOUND);
      case SharedItem shared -> shared;
      default -> throw ApiException.withMessage(ErrorCode.INVALID_INPUT, "공용 짐에서만 할 수 있어요.");
    };
  }

  /** 표시가 없던 짐도 '샀어요'로 등록하면 표시가 함께 켜진다(log 표시 없이 '샀어요'). */
  @Transactional
  public void markBought(SharedItem item) {
    item.changeNeedsPurchase(true);
    items.flush();
  }

  public static OwnItem own(SharedItem item) {
    return new OwnItem(item, item.getValues());
  }
}
