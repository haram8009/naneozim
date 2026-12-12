package com.naneozim.expense.api;

import com.naneozim.expense.application.NewExpense;
import java.math.BigDecimal;
import java.util.List;

/** openapi CreateExpenseRequest. 범위와 멤버는 서비스가 정해진 문구로 본다(api.md 오류 코드). */
public record CreateExpenseRequest(
    String title,
    BigDecimal amountWon,
    Long payerMemberId,
    List<Long> shareMemberIds,
    Long itemId,
    Long itemVersion) {

  NewExpense toNewExpense() {
    return new NewExpense(
        title, Won.of(amountWon), payerMemberId, shareMemberIds, itemId, itemVersion);
  }
}
