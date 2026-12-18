package com.naneozim.member.application;

import com.naneozim.common.error.ApiException;
import com.naneozim.common.error.ErrorCode;
import com.naneozim.member.domain.Member;
import com.naneozim.member.domain.MemberRepository;
import com.naneozim.trip.domain.Trip;
import com.naneozim.trip.domain.TripRepository;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 방에서 쓰는 이름 고치기(S4). 자기 이름은 누구나, 다른 멤버 이름은 방장만. 참여와 같이 trip 행을 잠그고 이름을 센다(api.md 방과 멤버,
 * member_trip_name_active_uk).
 */
@Service
public class MemberRename {

  private final Membership membership;
  private final TripRepository trips;
  private final MemberRepository members;

  MemberRename(Membership membership, TripRepository trips, MemberRepository members) {
    this.membership = membership;
    this.trips = trips;
    this.members = members;
  }

  public record Renamed(long memberId, String name) {}

  @Transactional
  public Renamed rename(long tripId, long userId, long memberId, String rawName) {
    membership.requireMemberId(tripId, userId);
    Trip trip =
        trips.findForUpdate(tripId).orElseThrow(() -> ApiException.of(ErrorCode.TRIP_NOT_FOUND));
    List<Member> active = members.findByTripIdAndLeftAtIsNullOrderByJoinedAtAscIdAsc(tripId);
    Member caller =
        active.stream()
            .filter(m -> m.getUserId() == userId)
            .findFirst()
            .orElseThrow(() -> ApiException.of(ErrorCode.TRIP_NOT_FOUND));
    Member target =
        active.stream()
            .filter(m -> m.getId() == memberId)
            .findFirst()
            .orElseThrow(() -> ApiException.of(ErrorCode.NOT_FOUND));
    if (target.getId().longValue() != caller.getId()
        && !Objects.equals(trip.getHostMemberId(), caller.getId())) {
      throw ApiException.withMessage(ErrorCode.FORBIDDEN, "다른 멤버 이름은 방장만 고칠 수 있어요.");
    }
    String name = validName(rawName);
    if (name.equals(target.getName())) {
      return new Renamed(memberId, name);
    }
    if (active.stream().anyMatch(m -> m.getName().equals(name))) {
      throw ApiException.of(ErrorCode.MEMBER_NAME_DUPLICATE);
    }
    members.rename(memberId, name);
    return new Renamed(memberId, name);
  }

  /** 앞뒤 공백을 지운 1~10자(코드 포인트, S3 이름 규칙). */
  private static String validName(String rawName) {
    String name = rawName.strip();
    int length = name.codePointCount(0, name.length());
    if (length < 1 || length > 10) {
      throw ApiException.withMessage(ErrorCode.INVALID_INPUT, "이름은 1~10자로 써 주세요.");
    }
    return name;
  }
}
