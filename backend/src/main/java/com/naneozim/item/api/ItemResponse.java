package com.naneozim.item.api;

import com.naneozim.item.application.OwnItem;
import com.naneozim.item.domain.Item;
import com.naneozim.item.domain.ItemCategory;
import com.naneozim.item.domain.ItemLocation;
import com.naneozim.item.domain.PackingValues;
import com.naneozim.item.domain.PersonalItem;
import com.naneozim.item.domain.SharedItem;

/**
 * openapi ItemResponse. 짐을 바꾼 사람에게 돌려줄 때와 공용 짐 목록(홈, 다른 멤버의 짐)에 쓴다. 다른 멤버의 개인·필수 짐은 view의 조립기가 따로
 * 만든다(ADR 0004).
 */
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
    PurchaseExpenseSummary purchaseExpense,
    CatalogCandidate catalogItem,
    ItemConditions conditions) {

  /** 짐의 품목과 표준명(AI·N, log 12/22). 짐 수정 화면이 고른 품목으로 다시 연다. */
  public record CatalogCandidate(long catalogItemId, String name) {}

  /**
   * 구매 지출(S21). canDelete는 보는 사람 기준이라 OwnItem을 만든 쪽이 보는 사람으로 채운다. payerLeft는 결제자가 나갔는지(S22),
   * payerWithdrawn은 탈퇴했는지.
   */
  public record PurchaseExpenseSummary(
      long expenseId,
      String payerName,
      boolean payerLeft,
      boolean payerWithdrawn,
      long amountWon,
      boolean canDelete) {}

  /** 조립기(view)는 공용 짐 목록에만 쓴다. */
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
        own.purchase() == null
            ? null
            : new PurchaseExpenseSummary(
                own.purchase().expenseId(),
                own.purchase().payerName(),
                own.purchase().payerLeft(),
                own.purchase().payerWithdrawn(),
                own.purchase().amountWon(),
                own.purchase().canDelete()),
        item.getCatalogItemId() == null
            ? null
            : new CatalogCandidate(item.getCatalogItemId(), item.getCatalogItemName()),
        ItemConditions.of(v.conditions()));
  }
}
