package com.naneozim.carriage.api;

import com.naneozim.carriage.application.Confirmation;
import com.naneozim.common.security.LoginUser;
import java.time.OffsetDateTime;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ConfirmationController {

  private final Confirmation confirmation;

  ConfirmationController(Confirmation confirmation) {
    this.confirmation = confirmation;
  }

  /** openapi ConfirmationResponse. */
  record ConfirmationResponse(OffsetDateTime confirmedAt) {}

  /** 목록 확정(S19, NT21, NT27). 409의 latest는 막는 것. */
  @PostMapping("/trips/{tripId}/me/confirmation")
  ConfirmationResponse confirm(@AuthenticationPrincipal LoginUser user, @PathVariable long tripId) {
    return new ConfirmationResponse(
        ConfirmIssue.time(confirmation.confirm(tripId, user.userId(), ConfirmIssue::of)));
  }

  /** 확정 취소(S19). */
  @DeleteMapping("/trips/{tripId}/me/confirmation")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void cancel(@AuthenticationPrincipal LoginUser user, @PathVariable long tripId) {
    confirmation.cancel(tripId, user.userId());
  }
}
