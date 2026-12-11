package com.naneozim.expense.api;

import com.naneozim.common.security.LoginUser;
import com.naneozim.expense.application.ExpenseService;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ExpenseController {

  private final ExpenseService expenses;

  ExpenseController(ExpenseService expenses) {
    this.expenses = expenses;
  }

  /** 지출 등록(S11, NT39~NT42). 같은 멱등키면 처음 만든 지출을 200으로. */
  @PostMapping("/trips/{tripId}/expenses")
  ResponseEntity<ExpenseResponse> create(
      @AuthenticationPrincipal LoginUser user,
      @PathVariable long tripId,
      @RequestHeader("Idempotency-Key") UUID key,
      @RequestBody CreateExpenseRequest body) {
    ExpenseService.Created result =
        expenses.create(tripId, user.userId(), key, body.toNewExpense());
    return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
        .body(ExpenseResponse.of(result.detail()));
  }
}
