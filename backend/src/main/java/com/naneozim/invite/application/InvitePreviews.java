package com.naneozim.invite.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.invite.domain.InviteRepository;
import com.naneozim.member.domain.Member;
import com.naneozim.member.domain.MemberRepository;
import com.naneozim.trip.domain.Trip;
import com.naneozim.trip.domain.TripRepository;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 초대 링크로 본 여행방(S3). 미리보기는 개요와 인원 마감만, 이름 입력 조회는 이름만 담는다(api.md 보는 사람에 따라 빠지는 것, NT07). 열 수 없는 토큰은
 * 이유와 관계없이 404 INVITE_NOT_FOUND다.
 */
@Service
public class InvitePreviews {

  private final InviteRepository invites;
  private final TripRepository trips;
  private final MemberRepository members;

  InvitePreviews(InviteRepository invites, TripRepository trips, MemberRepository members) {
    this.invites = invites;
    this.trips = trips;
    this.members = members;
  }

  /** userId는 로그인하지 않았으면 null. */
  @Transactional(readOnly = true)
  public Preview preview(String token, Long userId) {
    long tripId = usableTripId(token);
    Trip trip = trips.findById(tripId).orElseThrow();
    List<Member> active = members.findByTripIdAndLeftAtIsNullOrderByJoinedAtAscIdAsc(tripId);
    return new Preview(
        trip.getDestination(),
        trip.getCoverId(),
        trip.getStartDate(),
        trip.getEndDate(),
        active.size() >= Member.MAX_PER_TRIP,
        joinedTripId(active, trip, userId));
  }

  @Transactional(readOnly = true)
  public Names names(String token, long userId) {
    long tripId = usableTripId(token);
    Trip trip = trips.findById(tripId).orElseThrow();
    List<Member> active = members.findByTripIdAndLeftAtIsNullOrderByJoinedAtAscIdAsc(tripId);
    return new Names(
        active.stream().map(Member::getName).toList(),
        active.size() >= Member.MAX_PER_TRIP,
        joinedTripId(active, trip, userId));
  }

  /** 참여할 수 있는 토큰의 여행방. 열 수 없으면 404 INVITE_NOT_FOUND. */
  public long usableTripId(String token) {
    return invites
        .findUsableTripId(token)
        .orElseThrow(() -> ApiException.of(ErrorCode.INVITE_NOT_FOUND));
  }

  /** 부른 사람이 나가지 않은 멤버일 때만 방의 공개 ID를 준다(NT12, ADR 0009). */
  private static String joinedTripId(List<Member> active, Trip trip, Long userId) {
    if (userId == null) {
      return null;
    }
    return active.stream().anyMatch(m -> m.belongsTo(userId)) ? trip.getPublicId() : null;
  }

  public record Preview(
      String destination,
      Integer coverId,
      LocalDate startDate,
      LocalDate endDate,
      boolean full,
      String joinedTripId) {}

  public record Names(List<String> memberNames, boolean full, String joinedTripId) {}
}
