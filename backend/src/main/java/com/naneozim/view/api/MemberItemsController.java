package com.naneozim.view.api;

import com.naneozim.common.security.LoginUser;
import com.naneozim.view.application.MemberItemsAssembler;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
class MemberItemsController {

  private final MemberItemsAssembler assembler;

  MemberItemsController(MemberItemsAssembler assembler) {
    this.assembler = assembler;
  }

  /** 다른 멤버의 짐(S17, NT17, NT18, NT37). 비공개 짐은 무게 합계만. */
  @GetMapping("/trips/{tripId}/members/{memberId}/items")
  MemberItemsResponse getMemberItems(
      @AuthenticationPrincipal LoginUser user,
      @PathVariable long tripId,
      @PathVariable long memberId) {
    return MemberItemsResponse.of(assembler.assemble(tripId, user.userId(), memberId));
  }
}
