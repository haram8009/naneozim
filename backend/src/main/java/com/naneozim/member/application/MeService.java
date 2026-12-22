package com.naneozim.member.application;

import com.naneozim.common.security.LoginAccounts;
import com.naneozim.member.domain.MemberRepository;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MeService {

  private final MemberRepository members;
  private final LoginAccounts accounts;

  MeService(MemberRepository members, LoginAccounts accounts) {
    this.members = members;
    this.accounts = accounts;
  }

  /** 사이트를 열면 보낼 방의 공개 ID: 나가지 않았고 닫히지 않은 방 중 마지막으로 연 방(S3, NT75). 계정이 지워졌으면 401. */
  @Transactional(readOnly = true)
  public Optional<String> lastTripId(long userId) {
    accounts.require(userId);
    return members.findOpenTripPublicIdsByLastOpened(userId, Limit.of(1)).stream().findFirst();
  }
}
