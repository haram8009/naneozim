package com.naneozim.invite.api;

import com.naneozim.common.security.LoginUser;
import com.naneozim.invite.application.InviteLinks;
import com.naneozim.invite.application.InvitePreviews;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
class InviteController {

  private final InviteLinks links;
  private final InvitePreviews previews;

  InviteController(InviteLinks links, InvitePreviews previews) {
    this.links = links;
    this.previews = previews;
  }

  /** 초대 링크(S2, NT04). */
  @GetMapping("/trips/{tripId}/invite")
  InviteResponse getInvite(@AuthenticationPrincipal LoginUser user, @PathVariable long tripId) {
    return new InviteResponse(links.inviteUrl(tripId, user.userId()));
  }

  /** 미리보기. 로그인 없이 열린다(S3, NT07). 로그인하지 않았으면 user는 null이다. */
  @GetMapping("/invites/{token}")
  InvitePreviewResponse getInvitePreview(
      @AuthenticationPrincipal LoginUser user, @PathVariable String token) {
    var p = previews.preview(token, user == null ? null : user.userId());
    return new InvitePreviewResponse(
        p.destination(), p.coverId(), p.startDate(), p.endDate(), p.full(), p.joinedTripId());
  }

  /** 이름 입력 화면의 이미 참여한 사람(log 이름 입력의 멤버 이름). */
  @GetMapping("/invites/{token}/members")
  InviteMembersResponse getInviteMembers(
      @AuthenticationPrincipal LoginUser user, @PathVariable String token) {
    var n = previews.names(token, user.userId());
    return new InviteMembersResponse(n.memberNames(), n.full(), n.joinedTripId());
  }
}
