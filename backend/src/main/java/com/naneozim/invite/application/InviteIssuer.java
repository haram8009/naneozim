package com.naneozim.invite.application;

import com.naneozim.invite.domain.Invite;
import com.naneozim.invite.domain.InviteRepository;
import java.security.SecureRandom;
import java.util.Base64;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 여행방의 초대 링크를 만든다(S2). 토큰은 추측할 수 없는 256비트 무작위 값이고 방 ID를 담지 않는다(data-model invite). */
@Service
public class InviteIssuer {

  private static final SecureRandom RANDOM = new SecureRandom();

  private final InviteRepository invites;

  InviteIssuer(InviteRepository invites) {
    this.invites = invites;
  }

  /** 지금 링크를 폐기하고 새로 만든다. 내보낸 사람이 이전 링크로 다시 참여하지 못한다(S4). 내보내기 트랜잭션 안에서만 부른다. */
  @Transactional(propagation = Propagation.MANDATORY)
  public Invite reissue(long tripId) {
    invites.revokeActive(tripId);
    return issue(tripId);
  }

  /** 방 만들기 트랜잭션 안에서만 부른다. */
  @Transactional(propagation = Propagation.MANDATORY)
  public Invite issue(long tripId) {
    byte[] bytes = new byte[32];
    RANDOM.nextBytes(bytes);
    String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    return invites.save(new Invite(tripId, token));
  }
}
