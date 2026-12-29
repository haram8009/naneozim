package com.naneozim.carriage.api;

import com.naneozim.carriage.application.CarriageCheck;
import com.naneozim.carriage.application.CarriageCheck.Preview;
import com.naneozim.common.security.LoginUser;
import com.naneozim.item.domain.ItemLocation;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class CarriagePreviewController {

  private final CarriageCheck check;

  CarriagePreviewController(CarriageCheck check) {
    this.check = check;
  }

  /** openapi CarriagePreviewResponse. */
  record CarriagePreviewResponse(
      boolean catalogMatched,
      Integer estimatedWeightG,
      boolean restricted,
      CarriageByLocation carriage,
      ItemLocation defaultLocation) {}

  /** 짐 추가·수정 화면의 저장 전 판정과 예상 무게(S10, S19). */
  @GetMapping("/trips/{tripId}/me/carriage-preview")
  CarriagePreviewResponse preview(
      @AuthenticationPrincipal LoginUser user,
      @PathVariable long tripId,
      @RequestParam String name,
      @RequestParam(defaultValue = "1") int quantity,
      @RequestParam(required = false) Long excludeItemId) {
    Preview p = check.preview(tripId, user.userId(), name, quantity, excludeItemId);
    return new CarriagePreviewResponse(
        p.catalogMatched(),
        p.estimatedWeightG(),
        p.restricted(),
        CarriageByLocation.of(p.carriage()),
        p.defaultLocation());
  }
}
