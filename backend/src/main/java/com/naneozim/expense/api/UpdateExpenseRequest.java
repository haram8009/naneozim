package com.naneozim.expense.api;

import com.naneozim.expense.application.ExpenseChange;
import java.math.BigDecimal;
import java.util.List;

/** openapi UpdateExpenseRequest. 보낸 필드만 바꾼다. */
public record UpdateExpenseRequest(
    Long version,
    String title,
    BigDecimal amountWon,
    Long payerMemberId,
    List<Long> shareMemberIds) {

  ExpenseChange toChange() {
    return new ExpenseChange(version, title, Won.of(amountWon), payerMemberId, shareMemberIds);
  }
}
