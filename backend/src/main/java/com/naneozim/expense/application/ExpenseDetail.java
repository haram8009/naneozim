package com.naneozim.expense.application;

import com.naneozim.expense.domain.Expense;
import java.util.List;

/**
 * 부른 사람 기준의 지출. canEdit은 등록자와 방장만 true(api.md 경비·정산). 나눌 사람은 지연 로딩이라 트랜잭션 안에서 값으로 꺼내 둔다
 * (open-in-view 끔).
 */
public record ExpenseDetail(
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

  static ExpenseDetail of(Expense e, String itemName, boolean canEdit) {
    return new ExpenseDetail(
        e.getId(),
        e.getTitle(),
        e.getAmountWon(),
        e.getPayerMemberId(),
        List.copyOf(e.getShareMemberIds()),
        e.getItemId(),
        itemName,
        e.getRegisteredByMemberId(),
        canEdit,
        e.getVersion());
  }
}
