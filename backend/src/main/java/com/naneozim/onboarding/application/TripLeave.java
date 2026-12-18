package com.naneozim.onboarding.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.item.application.SharedItemAssigner;
import com.naneozim.member.application.Membership;
import com.naneozim.member.domain.Member;
import com.naneozim.member.domain.MemberRepository;
import com.naneozim.trip.domain.Trip;
import com.naneozim.trip.domain.TripRepository;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 방 나가기와 방장 넘기기(S22, api.md 방과 멤버). 참여와 같이 trip 행을 먼저 잠가, 넘기기와 나가기가 겹쳐도 방장이 남은 멤버 한 명이게 한다. 잠금 순서는
 * trip → member → item이다.
 */
@Service
public class TripLeave {

  static final String NOT_IN_TRIP = "그 멤버는 이 방에 없어요. 다시 골라 주세요.";
  static final String PICK_OTHER = "다른 멤버를 골라 주세요.";

  private final Membership membership;
  private final TripRepository trips;
  private final MemberRepository members;
  private final SharedItemAssigner shared;

  TripLeave(
      Membership membership,
      TripRepository trips,
      MemberRepository members,
      SharedItemAssigner shared) {
    this.membership = membership;
    this.trips = trips;
    this.members = members;
    this.shared = shared;
  }

  /** 방장이면 nextHostMemberId가, null이면 남은 멤버 중 무작위 한 명이 방장이 된다. 방장이 아니면 무시한다. 마지막 멤버면 방을 닫는다. */
  @Transactional
  public void leave(long tripId, long userId, Long nextHostMemberId) {
    Trip trip = lock(tripId, userId);
    List<Member> active = members.findByTripIdAndLeftAtIsNullOrderByJoinedAtAscIdAsc(tripId);
    Member me = caller(active, userId);
    List<Member> others = active.stream().filter(m -> m != me).toList();
    boolean host = Objects.equals(trip.getHostMemberId(), me.getId());
    if (host && nextHostMemberId != null) {
      requireOther(others, me, nextHostMemberId);
    }

    members.markLeft(me.getId(), Instant.now());
    shared.unassignAll(tripId, me.getId());
    if (others.isEmpty()) {
      trip.close();
    } else if (host) {
      trip.assignHost(
          nextHostMemberId != null
              ? nextHostMemberId
              : others.get(ThreadLocalRandom.current().nextInt(others.size())).getId());
    }
  }

  /** 방장만 넘긴다. 보낸 사람은 일반 멤버가 된다. */
  @Transactional
  public void transferHost(long tripId, long userId, long memberId) {
    Trip trip = lock(tripId, userId);
    List<Member> active = members.findByTripIdAndLeftAtIsNullOrderByJoinedAtAscIdAsc(tripId);
    Member me = caller(active, userId);
    if (!Objects.equals(trip.getHostMemberId(), me.getId())) {
      throw ApiException.withMessage(ErrorCode.FORBIDDEN, "방장만 할 수 있어요.");
    }
    requireOther(active, me, memberId);
    trip.assignHost(memberId);
  }

  /** 멤버가 아니면 잠그기 전에 거른다. 잠금을 기다리는 동안 나갔을 수 있어 잠근 뒤 {@link #caller}로 다시 본다. */
  private Trip lock(long tripId, long userId) {
    membership.requireMemberId(tripId, userId);
    return trips.findForUpdate(tripId).orElseThrow(() -> ApiException.of(ErrorCode.TRIP_NOT_FOUND));
  }

  /** 나가지 않은 멤버가 아니면 없는 방과 같은 404(api.md 공통 멤버 확인). */
  private static Member caller(List<Member> active, long userId) {
    return active.stream()
        .filter(m -> m.getUserId() == userId)
        .findFirst()
        .orElseThrow(() -> ApiException.of(ErrorCode.TRIP_NOT_FOUND));
  }

  private static void requireOther(List<Member> candidates, Member me, long memberId) {
    if (me.getId() == memberId) {
      throw ApiException.withMessage(ErrorCode.INVALID_INPUT, PICK_OTHER);
    }
    if (candidates.stream().noneMatch(m -> m.getId() == memberId)) {
      throw ApiException.withMessage(ErrorCode.INVALID_INPUT, NOT_IN_TRIP);
    }
  }
}
