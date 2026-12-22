package com.naneozim.view.api;

import com.naneozim.common.security.LoginUser;
import com.naneozim.view.application.MyTripsAssembler;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class MyTripsController {

  private final MyTripsAssembler myTrips;

  MyTripsController(MyTripsAssembler myTrips) {
    this.myTrips = myTrips;
  }

  /** 내 여행(#425). 진행 중·다가오는·지난 여행은 화면이 날짜로 나눈다. */
  @GetMapping("/me/trips")
  MyTripsResponse getMyTrips(@AuthenticationPrincipal LoginUser user) {
    return myTrips.assemble(user.userId());
  }
}
