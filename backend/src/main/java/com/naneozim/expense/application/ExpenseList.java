package com.naneozim.expense.application;

import com.naneozim.expense.domain.Expense;
import java.util.List;

/** 경비 목록(최근 것부터)과 여행 금액. 엔티티 대신 값으로 넘긴다(ADR 0004). */
public record ExpenseList(List<Row> rows, long tripAmountWon) {

  public record Row(
      long id,
      String title,
      long amountWon,
      long payerMemberId,
      int shareCount,
      Long itemId,
      long registeredByMemberId) {

    static Row of(Expense e) {
      return new Row(
          e.getId(),
          e.getTitle(),
          e.getAmountWon(),
          e.getPayerMemberId(),
          e.getShareMemberIds().size(),
          e.getItemId(),
          e.getRegisteredByMemberId());
    }
  }
}
