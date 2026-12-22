package com.naneozim.item.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.reference.application.Catalog;
import com.naneozim.reference.application.CatalogMatch;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 이름 확인에서 고른 품목(AI·N, log 12/22). 사전에 없는 번호는 400이다. 고른 품목으로 저장한 추가·수정을 세어 선택률(÷ READY 응답 수)을 본다.
 * 태그는 action(create·update)뿐이고 이름·사용자·방 ID는 넣지 않는다(log 12/21 '이름 매칭 지표와 끄기').
 */
@Component
class CatalogChoices {

  static final String CHOSEN = "naneozim.ai.catalog.chosen";

  private final Catalog catalog;
  private final MeterRegistry meters;

  CatalogChoices(Catalog catalog, MeterRegistry meters) {
    this.catalog = catalog;
    this.meters = meters;
  }

  CatalogMatch require(long catalogItemId) {
    return find(catalogItemId).orElseThrow(CatalogChoices::unknown);
  }

  /** 사전에서 찾기만 한다. 수정은 잠그기 전에 찾고, 짐을 찾은 뒤(404 먼저) 없으면 400으로 던진다. */
  Optional<CatalogMatch> find(long catalogItemId) {
    return catalog.byId(catalogItemId);
  }

  static ApiException unknown() {
    return ApiException.of(ErrorCode.INVALID_INPUT);
  }

  /** 커밋된 뒤에만 센다. 409 등으로 되돌린 요청은 세지 않는다. */
  void countAfterCommit(String action) {
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            meters.counter(CHOSEN, "action", action).increment();
          }
        });
  }
}
