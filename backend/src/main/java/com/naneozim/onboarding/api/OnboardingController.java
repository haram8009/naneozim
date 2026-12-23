package com.naneozim.onboarding.api;

import com.naneozim.common.security.LoginUser;
import com.naneozim.onboarding.application.TripCreation;
import com.naneozim.onboarding.application.TripJoin;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
class OnboardingController {

  private final TripCreation creation;
  private final TripJoin joining;

  OnboardingController(TripCreation creation, TripJoin joining) {
    this.creation = creation;
    this.joining = joining;
  }

  /** 여행방 만들기(S1, NT01~03, NT54). 새로 만들면 201, 같은 멱등키로 이미 만든 방이면 200과 같은 응답(#749). */
  @PostMapping("/trips")
  ResponseEntity<CreateTripResponse> create(
      @AuthenticationPrincipal LoginUser user,
      @RequestHeader(name = "Idempotency-Key", required = false) UUID key,
      @Valid @RequestBody CreateTripRequest body) {
    TripCreation.Created trip = creation.create(user.userId(), key, body.toNewTrip());
    return ResponseEntity.status(trip.created() ? HttpStatus.CREATED : HttpStatus.OK)
        .body(new CreateTripResponse(trip.tripId()));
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
