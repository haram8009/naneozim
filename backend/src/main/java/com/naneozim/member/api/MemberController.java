package com.naneozim.member.api;

import com.naneozim.common.security.CurrentUser;
import com.naneozim.member.application.MeService;
import com.naneozim.openapi.MemberApi;
import com.naneozim.openapi.model.MeResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

// 구현하지 않은 메서드는 생성된 MemberApi의 기본 구현(501)을 그대로 쓴다
@RestController
public class MemberController implements MemberApi {

  private final MeService me;
  private final CurrentUser currentUser;

  MemberController(MeService me, CurrentUser currentUser) {
    this.me = me;
    this.currentUser = currentUser;
  }

  @Override
  public ResponseEntity<MeResponse> getMe() {
    Long lastTripId = me.lastTripId(currentUser.get().userId()).orElse(null);
    return ResponseEntity.ok(new MeResponse(lastTripId));
  }
}
