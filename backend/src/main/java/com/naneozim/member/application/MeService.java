package com.naneozim.member.application;

import com.naneozim.member.domain.MemberRepository;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MeService {

  private final MemberRepository members;

  MeService(MemberRepository members) {
    this.members = members;
  }

  /** 사이트를 열면 보낼 방: 나가지 않았고 닫히지 않은 방 중 마지막으로 연 방(S3, NT75). */
  @Transactional(readOnly = true)
  public Optional<Long> lastTripId(long userId) {
    return members.findOpenTripIdsByLastOpened(userId, Limit.of(1)).stream().findFirst();
  }
}
