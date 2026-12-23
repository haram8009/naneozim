package com.naneozim.carriage.api;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.naneozim.carriage.application.DistributionApply;
import com.naneozim.carriage.application.DistributionPreviews;
import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.common.security.LoginUser;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
class DistributionController {
  private final DistributionPreviews previews;

  private final DistributionApply apply;

  DistributionController(DistributionPreviews previews, DistributionApply apply) {
    this.previews = previews;
    this.apply = apply;
  }

  record ApplyDistributionRequest(@NotNull UUID previewId) {
    @JsonAnySetter
    public void rejectExtra(String key, Object value) {
      throw ApiException.of(ErrorCode.INVALID_INPUT);
    }
  }

  record ApplyDistributionResponse(UUID previewId, List<Long> appliedItemIds) {}

  @PostMapping("/trips/{tripId}/distribution/apply")
  ApplyDistributionResponse apply(
      @AuthenticationPrincipal LoginUser user,
      @PathVariable long tripId,
      @RequestHeader("Idempotency-Key") UUID key,
      @Valid @RequestBody ApplyDistributionRequest body) {
    return new ApplyDistributionResponse(
        body.previewId(), apply.apply(tripId, user.userId(), key, body.previewId()));
  }

  @PostMapping("/trips/{tripId}/distribution/preview")
  DistributionPreview preview(
      @AuthenticationPrincipal LoginUser user, @PathVariable long tripId, HttpSession session) {
    return previews.preview(tripId, user.userId(), session.getId());
  }
}
