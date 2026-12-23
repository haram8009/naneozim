package com.naneozim.onboarding.api;

import com.naneozim.common.security.LoginUser;
import com.naneozim.onboarding.application.TripCreation;
import com.naneozim.onboarding.application.TripJoin;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class OnboardingController {

  private final TripCreation creation;
  private final TripJoin joining;

  OnboardingController(TripCreation creation, TripJoin joining) {
    this.creation = creation;
    this.joining = joining;
  }

  /** 여행방 만들기(S1, NT01~03, NT54). 멱등키 없이 프론트가 요청 중 버튼을 잠근다(log 여행방 만들기 중복 요청). */
  @PostMapping("/trips")
  @ResponseStatus(HttpStatus.CREATED)
  CreateTripResponse create(
      @AuthenticationPrincipal LoginUser user, @Valid @RequestBody CreateTripRequest body) {
    return new CreateTripResponse(creation.create(user.userId(), body.toNewTrip()));
  }

  /** 초대 링크로 참여(S3, NT09·NT11~13). 새로 참여하면 201, 이미 멤버면 200과 같은 응답. */
  @PostMapping("/invites/{token}/join")
  ResponseEntity<JoinTripResponse> join(
      @AuthenticationPrincipal LoginUser user,
      @PathVariable String token,
      @Valid @RequestBody JoinTripRequest body) {
    TripJoin.Joined joined = joining.join(user.userId(), token, body.name());
    return ResponseEntity.status(joined.created() ? HttpStatus.CREATED : HttpStatus.OK)
        .body(new JoinTripResponse(joined.tripId(), joined.memberId(), joined.betaCohort()));
  }
}
