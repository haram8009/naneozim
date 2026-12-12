package com.naneozim.view.api;

import com.naneozim.common.security.LoginUser;
import com.naneozim.view.application.TripHomeAssembler;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
class TripHomeController {

  private final TripHomeAssembler home;

  TripHomeController(TripHomeAssembler home) {
    this.home = home;
  }

  /** 여행방 홈(S1, S3, NT01, NT08). 멤버가 아니면 없는 방과 같은 404. */
  @GetMapping("/trips/{tripId}")
  TripHomeResponse getTripHome(@AuthenticationPrincipal LoginUser user, @PathVariable long tripId) {
    return home.assemble(tripId, user.userId());
  }
}
