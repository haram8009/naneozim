package com.naneozim.expense.api;

import com.naneozim.common.security.LoginUser;
import com.naneozim.expense.application.ExpenseEditor;
import com.naneozim.expense.application.ExpenseService;
import com.naneozim.item.api.ItemResponse;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ExpenseController {

  private final ExpenseService expenses;
  private final ExpenseEditor editor;

  ExpenseController(ExpenseService expenses, ExpenseEditor editor) {
    this.expenses = expenses;
    this.editor = editor;
  }

  /** 지출 등록(S11, NT39~NT42). 같은 멱등키면 처음 만든 지출을 200으로. itemId가 있으면 구매 지출(S21), 409의 latest는 짐. */
  @PostMapping("/trips/{tripId}/expenses")
  ResponseEntity<ExpenseResponse> create(
      @AuthenticationPrincipal LoginUser user,
      @PathVariable long tripId,
      @RequestHeader("Idempotency-Key") UUID key,
      @RequestBody CreateExpenseRequest body) {
    ExpenseService.Created result =
        expenses.create(tripId, user.userId(), key, body.toNewExpense(), ItemResponse::of);
    return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
        .body(ExpenseResponse.of(result.detail()));
  }

  /** 지출 수정(S12, NT72, NT73). 409의 latest는 부른 사람 기준의 최신 지출이다. */
  @PatchMapping("/trips/{tripId}/expenses/{expenseId}")
  ExpenseResponse update(
      @AuthenticationPrincipal LoginUser user,
      @PathVariable long tripId,
      @PathVariable long expenseId,
      @RequestBody UpdateExpenseRequest body) {
    return ExpenseResponse.of(
        editor.update(tripId, user.userId(), expenseId, body.toChange(), ExpenseResponse::of));
  }

  /** 지출 삭제(S12, NT43). */
  @DeleteMapping("/trips/{tripId}/expenses/{expenseId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void delete(
      @AuthenticationPrincipal LoginUser user,
      @PathVariable long tripId,
      @PathVariable long expenseId) {
    editor.delete(tripId, user.userId(), expenseId);
  }
}
