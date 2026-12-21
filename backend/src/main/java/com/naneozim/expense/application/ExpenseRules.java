package com.naneozim.expense.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.member.application.Membership;
import java.util.Collection;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Component;

/** 지출 입력 규칙(api.md 경비·정산 입력 규칙). 등록과 수정이 함께 쓴다. */
@Component
class ExpenseRules {

  static final long MAX_AMOUNT_WON = 100_000_000L;
  private static final String AMOUNT_RANGE = "금액은 1원부터 1억 원까지 넣을 수 있어요.";

  private final Membership membership;

  ExpenseRules(Membership membership) {
    this.membership = membership;
  }

  /** 앞뒤 공백을 지운 1~20자. */
  String title(String title) {
    String trimmed = title == null ? "" : title.strip();
    // DB VARCHAR(20)와 명세 maxLength처럼 문자(코드 포인트)로 센다
    if (trimmed.isEmpty() || trimmed.codePointCount(0, trimmed.length()) > 20) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    return trimmed;
  }

  long amount(Long amountWon) {
    if (amountWon == null) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    if (amountWon < 1 || amountWon > MAX_AMOUNT_WON) {
      throw ApiException.withMessage(ErrorCode.INVALID_INPUT, AMOUNT_RANGE);
    }
    return amountWon;
  }

  /** 결제자는 이 방의 나가지 않은 멤버(NT42). */
  long payer(long tripId, Long payerMemberId) {
    if (payerMemberId == null || !membership.isActiveMember(payerMemberId, tripId)) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    return payerMemberId;
  }

  /** 나눌 사람은 1명 이상이고 모두 이 방의 나가지 않은 멤버(NT40, NT42). 같은 ID는 한 번만 센다. */
  Collection<Long> shares(long tripId, Collection<Long> shareMemberIds) {
    return shares(tripId, shareMemberIds, Set.of());
  }

  /** 지출을 고칠 때의 결제자. 원래 결제자는 나갔어도 그대로 둘 수 있고, 바꾸면 나가지 않은 멤버여야 한다(S22, NT93·NT94). */
  long payer(long tripId, Long payerMemberId, long originalPayer) {
    return Objects.equals(payerMemberId, originalPayer)
        ? originalPayer
        : payer(tripId, payerMemberId);
  }

  /** 지출을 고칠 때의 나눌 사람. 원래 있던 멤버는 나갔어도 남길 수 있고, 새로 넣는 멤버는 나가지 않은 멤버여야 한다(S22, NT93·NT94). */
  Collection<Long> shares(long tripId, Collection<Long> shareMemberIds, Set<Long> original) {
    if (shareMemberIds == null
        || shareMemberIds.isEmpty()
        || shareMemberIds.stream()
            .anyMatch(
                id ->
                    id == null
                        || (!original.contains(id) && !membership.isActiveMember(id, tripId)))) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
    return shareMemberIds.stream().distinct().toList();
  }
}
