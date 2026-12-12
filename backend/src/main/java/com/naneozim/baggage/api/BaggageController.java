package com.naneozim.baggage.api;

import com.naneozim.baggage.application.BaggageService;
import com.naneozim.common.security.LoginUser;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class BaggageController {

  private final BaggageService baggage;

  BaggageController(BaggageService baggage) {
    this.baggage = baggage;
  }

  /** 수하물 허용량 직접 입력(S18, NT56). 값이 바뀌면 내 확정을 푼다. */
  @PutMapping("/trips/{tripId}/me/baggage")
  BaggageResponse update(
      @AuthenticationPrincipal LoginUser user,
      @PathVariable long tripId,
      @Valid @RequestBody UpdateBaggageRequest body) {
    return BaggageResponse.of(
        baggage.save(
            tripId,
            user.userId(),
            body.noFlight(),
            body.cabinAllowanceG(),
            body.checkedAllowanceG(),
            body.bagWeightG()));
  }
}
