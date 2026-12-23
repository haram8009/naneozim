package com.naneozim.member.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.member.domain.MemberRepository;
import com.naneozim.trip.domain.TripPublicId;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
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

  /**
   * 경로의 공개 ID(ADR 0009)로 방을 찾아, 부른 사람이 나가지 않은 멤버이면 그 방의 내부 ID를 준다. 모양이 틀리거나 없는 공개 ID, 멤버가 아닌 방은 모두
   * 없는 방과 같은 404 TRIP_NOT_FOUND다.
   */
  public long requireMemberTripId(String publicTripId, long userId) {
    if (!TripPublicId.isWellFormed(publicTripId)) {
      throw ApiException.of(ErrorCode.TRIP_NOT_FOUND);
    }
    return members
        .findActiveTripId(publicTripId, userId)
        .orElseThrow(() -> ApiException.of(ErrorCode.TRIP_NOT_FOUND));
  }

  /**
   * 멤버가 나가지 않았는지 보고, 커밋할 때까지 나가지 못하게 멤버 행을 잠근다(#173). 공용 짐 행을 잠근 뒤에는 {@link #lockWriterAndMembers}로
   * 이미 잠근 멤버에게만 부른다. 처음 잠그면 그 멤버의 나가기(trip → member → item)와 교착할 수 있다.
   */
  public boolean lockActiveMember(long memberId, long tripId) {
    return members.lockActive(memberId, tripId).isPresent();
  }

  /**
   * 지출·공용 짐을 쓰는 사람(#473, #484)과 넣을 멤버(#281, 공용 짐은 새 담당자) 중 나가지 않은 멤버의 행을 커밋할 때까지 FOR SHARE로 잠그고, 쓰는
   * 사람이 아직 나가지 않았는지 돌려준다. 넣을 멤버 중 나간 멤버는 건너뛰고, 판정은 잠근 뒤 {@link #isActiveMember}로 한다. 잠금 순서 trip →
   * member → item → expense에 맞춰 짐·지출 행보다 먼저 부른다. 여러 지출이 같은 멤버들을 잠가도 ID 순서라 서로 기다리지 않는다. 쿼리는 한 번이다.
   */
  public boolean lockWriterAndMembers(long tripId, long writer, Collection<Long> memberIds) {
    List<Long> ids =
        Stream.concat(Stream.of(writer), memberIds.stream())
            .filter(Objects::nonNull)
            .distinct()
            .toList();
    return members.lockActiveAll(tripId, ids).contains(writer);
  }

  public boolean lockForPacking(long tripId, long writer, Collection<Long> memberIds) {
    List<Long> ids =
        Stream.concat(Stream.of(writer), memberIds.stream())
            .filter(Objects::nonNull)
            .distinct()
            .toList();
    return members.lockForPacking(tripId, ids).contains(writer);
  }

  /** 나가지 않은 모든 멤버의 행을 ID 순서로 쓰기 잠금한다. 확정을 풀 수 있을 때 trip 행을 잠근 뒤 부른다. 잠근 멤버를 돌려준다. */
  public List<Long> lockAllForPacking(long tripId) {
    return members.lockAllForPacking(tripId);
  }

  public boolean isActiveMember(long memberId, long tripId) {
    return members.existsByIdAndTripIdAndLeftAtIsNull(memberId, tripId);
  }
}
