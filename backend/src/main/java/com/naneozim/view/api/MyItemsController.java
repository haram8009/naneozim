package com.naneozim.view.api;

import com.naneozim.common.security.LoginUser;
import com.naneozim.view.application.MyItemsAssembler;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
class MyItemsController {

  private final MyItemsAssembler assembler;

  MyItemsController(MyItemsAssembler assembler) {
    this.assembler = assembler;
  }

  /** 내 짐(S8, NT34), 반입 판정(S10). 화면이 보이는 동안 5초마다 부른다(ADR 0005). */
  @GetMapping("/trips/{tripId}/me/items")
  MyItemsResponse getMyItems(@AuthenticationPrincipal LoginUser user, @PathVariable long tripId) {
    return MyItemsResponse.of(assembler.forMe(tripId, user.userId()));
  }
}
