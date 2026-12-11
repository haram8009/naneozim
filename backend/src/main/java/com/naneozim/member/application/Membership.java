package com.naneozim.member.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.member.domain.MemberRepository;
import org.springframework.stereotype.Service;

/** 경로의 여행방에서 부른 사람이 멤버인지 확인한다(api.md 공통 멤버 확인). */
@Service
public class Membership {

  private final MemberRepository members;

  Membership(MemberRepository members) {
    this.members = members;
  }

  /** 나가지 않은 멤버의 ID. 멤버가 아니면 없는 방과 같은 404 TRIP_NOT_FOUND. */
  public long requireMemberId(long tripId, long userId) {
    return members
        .findActiveMemberId(tripId, userId)
        .orElseThrow(() -> ApiException.of(ErrorCode.TRIP_NOT_FOUND));
  }

  public boolean isActiveMember(long memberId, long tripId) {
    return members.existsByIdAndTripIdAndLeftAtIsNull(memberId, tripId);
  }
}
