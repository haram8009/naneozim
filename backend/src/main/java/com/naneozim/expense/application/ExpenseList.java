package com.naneozim.expense.application;

import com.naneozim.expense.domain.Expense;
import java.util.List;

/** 경비 목록(최근 것부터), 여행 금액, 정산(차액 합계가 0이 아니면 null). 엔티티 대신 값으로 넘긴다(ADR 0004). */
public record ExpenseList(
    List<Row> rows, long tripAmountWon, Settlement settlement, List<MemberName> members) {

  /** 정산에 나오는 멤버의 이름. 나간 멤버도 지출에 나오면 left로 남는다(S22). 탈퇴한 멤버는 left와 withdrawn이 모두 true다. */
  public record MemberName(long memberId, String name, boolean left, boolean withdrawn) {}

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
