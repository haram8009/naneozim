package com.naneozim.expense.application;

import java.util.List;

/** 지출 등록 입력. itemId가 있으면 구매 지출(#34). */
public record NewExpense(
    String title, Long amountWon, Long payerMemberId, List<Long> shareMemberIds, Long itemId) {}
