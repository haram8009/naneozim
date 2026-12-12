package com.naneozim.expense.api;

import com.naneozim.expense.application.ExpenseDetail;
import java.util.List;

/** openapi ExpenseResponse. 부른 사람 기준(canEdit). */
public record ExpenseResponse(
    long id,
    String title,
    long amountWon,
    long payerMemberId,
    List<Long> shareMemberIds,
    Long itemId,
    String itemName,
    long registeredByMemberId,
    boolean canEdit,
    long version) {

  public static ExpenseResponse of(ExpenseDetail d) {
    return new ExpenseResponse(
        d.id(),
        d.title(),
        d.amountWon(),
        d.payerMemberId(),
        d.shareMemberIds(),
        d.itemId(),
        d.itemName(),
        d.registeredByMemberId(),
        d.canEdit(),
        d.version());
  }
}
