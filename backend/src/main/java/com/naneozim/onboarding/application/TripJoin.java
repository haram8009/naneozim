package com.naneozim.onboarding.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.common.security.LoginAccounts;
import com.naneozim.invite.application.InvitePreviews;
import com.naneozim.item.application.DefaultItemList;
import com.naneozim.member.domain.Member;
import com.naneozim.member.domain.MemberRepository;
import com.naneozim.trip.domain.BetaCohort;
import com.naneozim.trip.domain.Trip;
import com.naneozim.trip.domain.TripRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 초대 링크로 참여(S3, NT09·NT11~13). trip 행을 잠그고 인원과 이름을 센다. 멤버와 필수 짐 값을 한 트랜잭션에서 만든다(api.md POST
 * /invites/{token}/join, ADR 0007 onboarding). 개인 짐은 참여한 뒤 고른다(api.md 처음 짐 고르기, {@link
 * InitialItemsChoice}).
 */
@Service
public class TripJoin {

  private final LoginAccounts accounts;
  private final InvitePreviews invites;
  private final TripRepository trips;
  private final MemberRepository members;
  private final DefaultItemList defaults;

  TripJoin(
      LoginAccounts accounts,
      InvitePreviews invites,
      TripRepository trips,
      MemberRepository members,
      DefaultItemList defaults) {
    this.accounts = accounts;
    this.invites = invites;
    this.trips = trips;
    this.members = members;
    this.defaults = defaults;
  }

  /** created는 새로 참여했으면 true, 이미 멤버였으면 false(200). */
  /** tripId는 공개 ID(ADR 0009). */
  public record Joined(String tripId, long memberId, BetaCohort betaCohort, boolean created) {}

  @Transactional
  public Joined join(long userId, String token, String rawName) {
    // 다시 참여는 member를 새로 넣지 않아 FK 검사가 없다. 늘 여행방보다 먼저 잠근다
    accounts.lock(userId);
    long tripId = invites.usableTripId(token);
    // 동시 참여가 서로의 커밋 전 멤버를 못 봐 7명이 되거나 이름이 겹치지 않게 잠근다
    Trip trip = trips.findForUpdate(tripId).orElseThrow();
    // 잠금을 기다리는 동안 방이 닫히거나 링크가 폐기됐을 수 있어 다시 본다
    invites.usableTripId(token);
    Optional<Member> existing = members.findByTripIdAndUserId(tripId, userId);
    if (existing.isPresent() && !existing.get().hasLeft()) {
      // 이미 멤버면 이름을 검사하지 않는다(NT12)
      return new Joined(trip.getPublicId(), existing.get().getId(), trip.getBetaCohort(), false);
    }

    String name = rawName.strip();
    int length = name.codePointCount(0, name.length());
    if (length < 1 || length > 10) {
      throw ApiException.withMessage(ErrorCode.INVALID_INPUT, "이름은 1~10자로 써 주세요.");
    }
    List<Member> active = members.findByTripIdAndLeftAtIsNullOrderByJoinedAtAscIdAsc(tripId);
    if (active.size() >= Member.MAX_PER_TRIP) {
      throw ApiException.of(ErrorCode.TRIP_FULL);
    }
    if (active.stream().anyMatch(m -> m.getName().equals(name))) {
      throw ApiException.of(ErrorCode.MEMBER_NAME_DUPLICATE);
    }

    if (existing.isPresent()) {
      // 다시 참여: 개인 짐과 고른 기록은 이어지고, 나간 동안 생긴 필수 짐의 값만 만든다(DefaultItemList)
      Member member = existing.get();
      member.rejoin(name);
      members.flush();
      defaults.createRequiredStates(tripId, member.getId());
      return new Joined(trip.getPublicId(), member.getId(), trip.getBetaCohort(), true);
    }
    Member member = members.saveAndFlush(new Member(tripId, userId, name));
    defaults.createRequiredStates(tripId, member.getId());
    return new Joined(trip.getPublicId(), member.getId(), trip.getBetaCohort(), true);
  }
}
