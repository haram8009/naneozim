package com.naneozim.item.application;

import java.util.Map;
import java.util.Optional;

/** 공용 짐의 구매 지출(S21). item이 expense를 모르도록 포트로 두고 expense가 구현한다(ADR 0007). */
public interface PurchaseExpenses {

  /** canDelete는 보는 사람이 그 지출의 등록자나 방장일 때만 true. 산 사람이 탈퇴했으면 payerLeft와 payerWithdrawn이 모두 true다. */
  record Purchase(
      long expenseId,
      String payerName,
      boolean payerLeft,
      boolean payerWithdrawn,
      long amountWon,
      boolean canDelete) {}

  /** 그 짐의 구매 지출. 트랜잭션이 끝날 때까지 지출 행을 잠근다. */
  Optional<Purchase> lock(long tripId, long itemId, long viewerMemberId);

  /** 그 방의 구매 지출을 짐 ID별로. 잠그지 않는다. */
  Map<Long, Purchase> inTrip(long tripId, long viewerMemberId);

  /** 공용 짐이면 보는 사람 기준의 구매 지출을 붙인다(api.md 담당·구매, ADR 0004). */
  default OwnItem attach(OwnItem own, long viewerMemberId) {
    return own.withPurchase(inTrip(own.item().getTripId(), viewerMemberId));
  }

  /** 나눌 사람 행은 FK로 함께 지워진다. */
  void delete(long expenseId);
}
