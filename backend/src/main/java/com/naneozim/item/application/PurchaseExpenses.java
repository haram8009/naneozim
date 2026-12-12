package com.naneozim.item.application;

import java.util.Optional;

/** 공용 짐의 구매 지출(S21). item이 expense를 모르도록 포트로 두고 expense가 구현한다(ADR 0007). */
public interface PurchaseExpenses {

  /** canDelete는 보는 사람이 그 지출의 등록자나 방장일 때만 true. */
  record Purchase(long expenseId, String payerName, long amountWon, boolean canDelete) {}

  /** 그 짐의 구매 지출. 트랜잭션이 끝날 때까지 지출 행을 잠근다. */
  Optional<Purchase> lock(long tripId, long itemId, long viewerMemberId);

  /** 나눌 사람 행은 FK로 함께 지워진다. */
  void delete(long expenseId);
}
