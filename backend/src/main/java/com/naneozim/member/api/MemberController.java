package com.naneozim.member.api;

import com.naneozim.common.security.LoginUser;
import com.naneozim.member.application.MeService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MemberController {

  private final MeService me;

  MemberController(MeService me) {
    this.me = me;
  }

  /** 사이트를 열면 보낼 방(S3, NT75). */
  @GetMapping("/me")
  MeResponse getMe(@AuthenticationPrincipal LoginUser user) {
    return new MeResponse(me.lastTripId(user.userId()).orElse(null));
  }
}
