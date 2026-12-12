package com.naneozim.view.api;

import com.naneozim.expense.application.ExpenseList;
import java.util.List;

/** openapi ExpenseListResponse. settlement는 정산 계산(#38) 전까지 null이다. */
record ExpenseListResponse(List<ExpenseSummary> items, long tripAmountWon, Settlement settlement) {

  static ExpenseListResponse of(ExpenseList list) {
    return new ExpenseListResponse(
        list.rows().stream().map(ExpenseSummary::of).toList(), list.tripAmountWon(), null);
  }

  record ExpenseSummary(
      long id,
      String title,
      long amountWon,
      long payerMemberId,
      int shareCount,
      Long itemId,
      long registeredByMemberId) {

    static ExpenseSummary of(ExpenseList.Row r) {
      return new ExpenseSummary(
          r.id(),
          r.title(),
          r.amountWon(),
          r.payerMemberId(),
          r.shareCount(),
          r.itemId(),
          r.registeredByMemberId());
    }
  }

  /** openapi Settlement. #38이 채운다. */
  record Settlement(List<SettlementMember> members, List<Transfer> transfers) {}

  record SettlementMember(long memberId, long paidWon, long owedWon, long balanceWon) {}

  record Transfer(long fromMemberId, long toMemberId, long amountWon) {}
}
