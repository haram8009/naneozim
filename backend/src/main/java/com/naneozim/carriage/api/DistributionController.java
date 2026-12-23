package com.naneozim.carriage.api;

import com.naneozim.carriage.application.DistributionPreviews;
import com.naneozim.common.security.LoginUser;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
class DistributionController {
  private final DistributionPreviews previews;

  DistributionController(DistributionPreviews previews) {
    this.previews = previews;
  }

  @PostMapping("/trips/{tripId}/distribution/preview")
  DistributionPreviews.Preview preview(
      @AuthenticationPrincipal LoginUser user, @PathVariable long tripId, HttpSession session) {
    return previews.preview(tripId, user.userId(), session.getId());
  }
}
