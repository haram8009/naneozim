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
   * trip 행(KEY SHARE) → 짐 행(FOR NO KEY UPDATE) 순서로 잠근다. 짐 삭제·이름 바꾸기와 같은 순서라 교착이 없고(지출 INSERT의 trip
   * FK 검사가 삭제의 trip 잠금을 기다리게 되는 것을 막는다), 해제(PATCH)와는 짐 행에서 하나씩 처리된다(NT64). itemVersion이 없으면 400, 볼
   * 수 없는 짐은 404, 공용 짐이 아니면 400.
   *
   * <p>공용 짐만 잠근다. 지출 등록은 멤버를 잡고 있는데 개인·필수 짐의 수정은 짐을 잡은 채 멤버를 기다려, 그 짐까지 잠그면 교착한다(#484).
   */
  @Transactional
  public SharedItem lock(long tripId, long me, long itemId, Long itemVersion) {
    if (itemVersion == null) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    jdbc.sql("select id from trip where id = :tripId for key share")
        .param("tripId", tripId)
        .query(Long.class)
        .single();
    jdbc.sql(
            """
            select id from item where id = :id and trip_id = :tripId and category = 'SHARED'
            for no key update
            """)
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
}
