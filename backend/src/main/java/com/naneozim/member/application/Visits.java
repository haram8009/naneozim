package com.naneozim.member.application;

import com.naneozim.member.domain.MemberRepository;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 마지막으로 연 방 기록(S3, NT75). 사이트를 열면 이 방으로 보낸다. */
@Service
public class Visits {

  private final Membership membership;
  private final MemberRepository members;

  Visits(Membership membership, MemberRepository members) {
    this.membership = membership;
    this.members = members;
  }

  @Transactional
  public void record(long tripId, long userId) {
    members.markOpened(membership.requireMemberId(tripId, userId), Instant.now());
  }
}
