package com.naneozim.item.application;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.naneozim.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.IllegalTransactionStateException;

// checkLocked는 짐 행을 잠근 트랜잭션(ItemChecker.check) 안에서만 부를 수 있다
@IntegrationTest
class SharedItemCheckLockedTest {

  @Autowired SharedItemAssigner assigner;

  @Test
  void 트랜잭션_없이_부르면_거절한다() {
    assertThatThrownBy(() -> assigner.checkLocked(null, 1L, true, 0L, own -> null))
        .isInstanceOf(IllegalTransactionStateException.class);
  }
}
