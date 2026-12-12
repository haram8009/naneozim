package com.naneozim.expense.application;

import java.util.List;

/** 지출 수정 입력. null인 필드는 바꾸지 않는다. itemId는 바꾸지 않는다(api.md 경비·정산). */
public record ExpenseChange(
    Long version, String title, Long amountWon, Long payerMemberId, List<Long> shareMemberIds) {}
