package com.naneozim.recommendation.api;

import com.naneozim.common.security.LoginUser;
import com.naneozim.recommendation.application.ScanConfirmation;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
record ScanConfirmController(ScanConfirmation confirmation) {
  @PostMapping("/trips/{tripId}/items/scan-confirm")
  ScanConfirmResponse confirm(
      @PathVariable long tripId,
      @AuthenticationPrincipal LoginUser user,
      @Valid @RequestBody ScanConfirmRequest request) {
    return confirmation.confirm(tripId, user.userId(), request);
  }
}
