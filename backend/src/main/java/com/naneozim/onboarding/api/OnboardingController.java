package com.naneozim.onboarding.api;

import com.naneozim.common.security.LoginUser;
import com.naneozim.onboarding.application.TripCreation;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class OnboardingController {

  private final TripCreation creation;

  OnboardingController(TripCreation creation) {
    this.creation = creation;
  }

  /** 여행방 만들기(S1, NT01~03, NT54). 멱등키 없이 프론트가 요청 중 버튼을 잠근다(log 여행방 만들기 중복 요청). */
  @PostMapping("/trips")
  @ResponseStatus(HttpStatus.CREATED)
  CreateTripResponse create(
      @AuthenticationPrincipal LoginUser user, @Valid @RequestBody CreateTripRequest body) {
    return new CreateTripResponse(creation.create(user.userId(), body.toNewTrip()));
  }
}
