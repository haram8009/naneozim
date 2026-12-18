package com.naneozim.onboarding.api;

import com.naneozim.common.security.LoginUser;
import com.naneozim.onboarding.application.TripLeave;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 방 나가기와 방장 넘기기(S22, api.md 방과 멤버). */
@RestController
class TripLeaveController {

  private final TripLeave leaving;

  TripLeaveController(TripLeave leaving) {
    this.leaving = leaving;
  }

  @PostMapping("/trips/{tripId}/me/leave")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void leave(
      @AuthenticationPrincipal LoginUser user,
      @PathVariable long tripId,
      @Valid @RequestBody LeaveTripRequest body) {
    leaving.leave(tripId, user.userId(), body.nextHostMemberId());
  }

  @PutMapping("/trips/{tripId}/host")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void transferHost(
      @AuthenticationPrincipal LoginUser user,
      @PathVariable long tripId,
      @Valid @RequestBody TransferHostRequest body) {
    leaving.transferHost(tripId, user.userId(), body.memberId());
  }
}
