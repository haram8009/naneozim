package com.naneozim.view.api;

import com.naneozim.common.security.LoginUser;
import com.naneozim.expense.api.ExpenseResponse;
import com.naneozim.expense.application.ExpenseService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** 경비 화면의 조회(api.md 화면 → API 지도 경비). 지출과 정산은 모든 멤버에게 보이고, 다른 점은 canEdit뿐이다. */
@RestController
class ExpenseViewController {

  private final ExpenseService expenses;

  ExpenseViewController(ExpenseService expenses) {
    this.expenses = expenses;
  }

  /** 지출 목록(최근 것부터)과 여행 금액. 정산은 #38에서 붙인다. */
  @GetMapping("/trips/{tripId}/expenses")
  ExpenseListResponse list(@AuthenticationPrincipal LoginUser user, @PathVariable long tripId) {
    return ExpenseListResponse.of(expenses.list(tripId, user.userId()));
  }

  @GetMapping("/trips/{tripId}/expenses/{expenseId}")
  ExpenseResponse get(
      @AuthenticationPrincipal LoginUser user,
      @PathVariable long tripId,
      @PathVariable long expenseId) {
    return ExpenseResponse.of(expenses.get(tripId, user.userId(), expenseId));
  }
}
