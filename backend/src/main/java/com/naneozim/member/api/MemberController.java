package com.naneozim.member.api;

import com.naneozim.common.security.LoginUser;
import com.naneozim.member.application.MeService;
import com.naneozim.member.application.Visits;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MemberController {

  private final MeService me;
  private final Visits visits;

  MemberController(MeService me, Visits visits) {
    this.me = me;
    this.visits = visits;
  }

  /** 사이트를 열면 보낼 방과 본인의 카카오계정 이메일(S3, NT75). */
  @GetMapping("/me")
  MeResponse getMe(@AuthenticationPrincipal LoginUser user) {
    return new MeResponse(me.lastTripId(user.userId()).orElse(null), user.email());
  }

  /** 방에 들어갈 때 한 번. GET은 기록하지 않는다(log 마지막으로 연 방 기록). */
  @PostMapping("/trips/{tripId}/visits")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void recordVisit(@AuthenticationPrincipal LoginUser user, @PathVariable long tripId) {
    visits.record(tripId, user.userId());
  }
}
