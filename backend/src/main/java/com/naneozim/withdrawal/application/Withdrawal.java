package com.naneozim.withdrawal.application;

import com.naneozim.auth.infra.KakaoClient;
import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.common.error.SafeThrowable;
import com.naneozim.recommendation.application.ItemAnalyses;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 회원 탈퇴(#470). 카카오 연결을 먼저 끊고 우리 기록을 지운다. 카카오 호출은 트랜잭션 밖에서 한다. 연결만 끊기고 삭제가 실패해도, 다시 부르면 카카오가 끊을 연결이
 * 없다고 답해 끝까지 간다.
 */
@Service
public class Withdrawal {

  private static final Logger log = LoggerFactory.getLogger(Withdrawal.class);

  private final KakaoClient kakao;
  private final AccountErasure erasure;
  private final ItemAnalyses analyses;

  Withdrawal(KakaoClient kakao, AccountErasure erasure, ItemAnalyses analyses) {
    this.kakao = kakao;
    this.erasure = erasure;
    this.analyses = analyses;
  }

  /** 계정이 이미 없으면 카카오를 부르지 않고 그대로 끝난다. 실패하면 지운 것 없이 500 INTERNAL_ERROR. */
  public void withdraw(long userId) {
    boolean erased;
    try {
      Optional<Long> kakaoUserId = erasure.kakaoUserId(userId);
      if (kakaoUserId.isEmpty()) {
        analyses.forget(userId);
        return;
      }
      kakao.unlink(kakaoUserId.get());
      erased = erasure.erase(userId);
    } catch (RuntimeException e) {
      log.error("회원 탈퇴 실패 {}", SafeThrowable.describe(e));
      throw ApiException.withMessage(ErrorCode.INTERNAL_ERROR, "탈퇴하지 못했어요. 잠시 뒤 다시 시도해 주세요.");
    }
    // 메모리는 되돌릴 수 없어 커밋한 뒤에 지운다
    analyses.forget(userId);
    if (erased) {
      // 백업을 되살린 뒤 같은 계정을 다시 지울 때 이 줄을 찾는다(infra/README.md). 모양을 바꾸면 함께 고친다
      log.info("회원 탈퇴 userId={}", userId);
    }
  }
}
