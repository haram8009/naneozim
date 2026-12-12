package com.naneozim.invite.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.invite.domain.InviteRepository;
import com.naneozim.member.application.Membership;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 초대 링크 조회(S2, NT04). 멤버 누구나 받는다. 공유 문구는 프론트가 만든다(api.md). */
@Service
public class InviteLinks {

  private final Membership membership;
  private final InviteRepository invites;
  private final String publicOrigin;

  InviteLinks(
      Membership membership,
      InviteRepository invites,
      @Value("${app.public-origin}") String publicOrigin) {
    this.membership = membership;
    this.invites = invites;
    this.publicOrigin = publicOrigin;
  }

  /** 프론트 미리보기 주소(/invites/{token}). 방 ID를 담지 않는다. */
  @Transactional(readOnly = true)
  public String inviteUrl(long tripId, long userId) {
    membership.requireMemberId(tripId, userId);
    String token =
        invites
            .findActiveToken(tripId)
            // 방마다 만들 때 하나 생기고 재발급은 보류라 없을 수 없다(log 12/07)
            .orElseThrow(() -> ApiException.of(ErrorCode.TRIP_NOT_FOUND));
    return publicOrigin + "/invites/" + token;
  }
}
