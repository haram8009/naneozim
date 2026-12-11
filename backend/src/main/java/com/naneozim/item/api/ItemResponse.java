package com.naneozim.item.api;

import com.naneozim.item.application.OwnItem;
import com.naneozim.item.domain.Item;
import com.naneozim.item.domain.ItemCategory;
import com.naneozim.item.domain.ItemLocation;
import com.naneozim.item.domain.PackingValues;
import com.naneozim.item.domain.PersonalItem;
import com.naneozim.item.domain.SharedItem;

/** openapi ItemResponse. 짐을 바꾼 사람에게 돌려줄 때만 쓰고, 다른 멤버의 짐은 view의 조립기가 만든다(ADR 0004). */
public record ItemResponse(
    long id,
    ItemCategory category,
    String name,
    int quantity,
    Integer weightG,
    boolean weightEstimated,
    ItemLocation location,
    boolean checked,
    long version,
    Boolean visible,
    Boolean needsPurchase,
    Long assigneeMemberId,
    PurchaseExpenseSummary purchaseExpense) {

  /** 구매 지출(S21). #34·#36 전에는 늘 null. */
  public record PurchaseExpenseSummary(
      long expenseId, String payerName, long amountWon, boolean canDelete) {}

  /** 홈 조립기(view)도 공용 짐 목록을 이것으로 만든다. */
  public static ItemResponse of(OwnItem own) {
    Item item = own.item();
    PackingValues v = own.values();
    SharedItem shared = item instanceof SharedItem s ? s : null;
    return new ItemResponse(
        item.getId(),
        item.getCategory(),
        item.getName(),
        v.quantity(),
        v.weightG(),
        v.weightEstimated(),
        v.location(),
        v.checked(),
        item.getVersion(),
        item instanceof PersonalItem p ? p.isVisible() : null,
        shared == null ? null : shared.isNeedsPurchase(),
        shared == null ? null : shared.getAssigneeMemberId(),
        null);
  }
}
