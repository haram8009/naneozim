package com.naneozim.view.api;

import com.naneozim.expense.application.ExpenseList;
import java.util.List;

/** openapi ExpenseListResponse. settlement는 차액 합계가 0이 아니면 null이다(S13). */
record ExpenseListResponse(
    List<ExpenseSummary> items,
    long tripAmountWon,
    Settlement settlement,
    List<ExpenseMember> members) {

  static ExpenseListResponse of(ExpenseList list) {
    return new ExpenseListResponse(
        list.rows().stream().map(ExpenseSummary::of).toList(),
        list.tripAmountWon(),
        Settlement.of(list.settlement()),
        list.members().stream()
            .map(m -> new ExpenseMember(m.memberId(), m.name(), m.left(), m.withdrawn()))
            .toList());
  }

  /** openapi ExpenseMember. 나간 멤버도 지출에 나오면 left로 남는다(S22). 탈퇴한 멤버는 left와 withdrawn이 모두 true다. */
  record ExpenseMember(long memberId, String name, boolean left, boolean withdrawn) {}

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

  /** openapi Settlement. */
  record Settlement(List<SettlementMember> members, List<Transfer> transfers) {

    static Settlement of(com.naneozim.expense.application.Settlement s) {
      if (s == null) {
        return null;
      }
      return new Settlement(
          s.members().stream()
              .map(
                  m -> new SettlementMember(m.memberId(), m.paidWon(), m.owedWon(), m.balanceWon()))
              .toList(),
          s.transfers().stream()
              .map(t -> new Transfer(t.fromMemberId(), t.toMemberId(), t.amountWon()))
              .toList());
    }
  }

  record SettlementMember(long memberId, long paidWon, long owedWon, long balanceWon) {}

  record Transfer(long fromMemberId, long toMemberId, long amountWon) {}
}
